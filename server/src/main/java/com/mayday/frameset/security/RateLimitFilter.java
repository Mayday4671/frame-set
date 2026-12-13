package com.mayday.frameset.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.mayday.frameset.setting.SystemSettings;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 基于客户端 IP 的轻量窗口限流过滤器。
 * <p>在 Spring Security 密码校验之前执行，防止登录/注册接口遭遇暴力破解与 BCrypt CPU 耗尽攻击，
 * 并限制匿名问题反馈及滑块验证码接口的高频刷取；支持通过后台全局配置实时开关。</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final long WINDOW_MS = 60_000L;
    private static final int MAX_BUCKETS = 10_000;

    private final SystemSettings settings;
    private final ConcurrentHashMap<String, WindowBucket> buckets = new ConcurrentHashMap<>();

    public RateLimitFilter(SystemSettings settings) {
        this.settings = settings;
    }

    /** 按请求所属规则检查频率，超限时在进入业务处理前返回。 */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Rule rule = matchRule(request.getMethod(), request.getServletPath());
        if (rule != null && settings.rateLimitEnabled()) {
            String clientIp = resolveClientIp(request);
            if (!tryAcquire(rule.key() + ":" + clientIp, rule.maxPerMinute(), System.currentTimeMillis())) {
                response.setStatus(429);
                response.setHeader(HttpHeaders.RETRY_AFTER, "60");
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                response.getWriter().write("{\"title\":\"Too Many Requests\",\"status\":429,\"detail\":\"请求过于频繁，请稍后再试\"}");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    /**
     * 匹配当前请求是否命中受限流保护的高敏感端点及每分钟最大次数。
     */
    static Rule matchRule(String method, String path) {
        if (path == null || method == null) return null;
        if (HttpMethod.POST.matches(method)) {
            return switch (path) {
                case "/api/admin/auth/login" -> new Rule("admin-login", 10);
                case "/api/admin/studio/provider" -> new Rule("admin-studio-provider", 90);
                case "/api/account/login" -> new Rule("user-login", 15);
                case "/api/account/register" -> new Rule("user-register", 8);
                case "/api/v1/feedback" -> new Rule("feedback", 6);
                case "/api/v1/captcha/slider/verify" -> new Rule("captcha-verify", 30);
                case "/api/v1/studio/optimize-prompt" -> new Rule("studio-optimize-prompt", 15);
                default -> null;
            };
        }
        if (HttpMethod.PUT.matches(method) && path.startsWith("/api/account/") && path.endsWith("/profile")) {
            return new Rule("account-profile", 10);
        }
        if (HttpMethod.GET.matches(method) && "/api/v1/captcha/slider".equals(path)) {
            return new Rule("captcha-issue", 30);
        }
        return null;
    }

    /** 合法 IPv4/IPv6 字符校验，拒绝伪造注入或超长字符串 */
    private static final java.util.regex.Pattern IP_PATTERN = java.util.regex.Pattern.compile("^[0-9a-fA-F:.]{2,45}$");

    /**
     * 尝试在 60 秒固定时间窗内扣减一次配额，超限时返回 {@code false}。
     * 满容时先清理过期桶，若仍满载则采取 Fail-Closed 拒绝新桶，严禁清空已有计数防清桶绕过。
     */
    boolean tryAcquire(String bucketKey, int limit, long nowMillis) {
        WindowBucket current = buckets.get(bucketKey);
        if (current == null && buckets.size() >= MAX_BUCKETS) {
            purgeExpired(nowMillis);
            if (buckets.size() >= MAX_BUCKETS) {
                return false;
            }
        }
        WindowBucket bucket = buckets.compute(bucketKey, (key, existing) -> {
            if (existing == null || nowMillis - existing.windowStart >= WINDOW_MS) {
                return new WindowBucket(nowMillis);
            }
            return existing;
        });
        return bucket.count.incrementAndGet() <= limit;
    }

    /**
     * 安全解析客户端真实 IP：仅当直连来源为本机回环（本地 Nuxt SSR / Nginx 代理）时读取
     * {@code X-Forwarded-For} 最右侧有效跳（标准反代追加到右侧，避免信任客户端可伪造的最左侧首跳）。
     */
    static String resolveClientIp(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        if ("127.0.0.1".equals(remote) || "::1".equals(remote) || "0:0:0:0:0:0:0:1".equals(remote)) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String[] hops = forwarded.split(",");
                for (int i = hops.length - 1; i >= 0; i--) {
                    String candidate = normalizeIp(hops[i]);
                    if (candidate != null) {
                        return candidate;
                    }
                }
            }
        }
        String normalizedRemote = normalizeIp(remote);
        return normalizedRemote != null ? normalizedRemote : "unknown";
    }

    private static String normalizeIp(String raw) {
        if (raw == null) return null;
        String trimmed = raw.strip();
        if (trimmed.regionMatches(true, 0, "::ffff:", 0, 7)) {
            trimmed = trimmed.substring(7);
        }
        return IP_PATTERN.matcher(trimmed).matches() ? trimmed : null;
    }

    /**
     * 每 5 分钟定时清理已过期的时间窗计数器，防止内存泄漏。
     */
    @Scheduled(initialDelay = 5, fixedDelay = 5, timeUnit = TimeUnit.MINUTES)
    void scheduledPurge() {
        purgeExpired(System.currentTimeMillis());
    }

    private void purgeExpired(long nowMillis) {
        buckets.entrySet().removeIf(entry -> nowMillis - entry.getValue().windowStart >= WINDOW_MS);
    }

    /** 请求匹配条件与限流额度。 */
    record Rule(String key, int maxPerMinute) {}

    /** 当前时间窗口内的请求计数。 */
    private static final class WindowBucket {
        final long windowStart;
        final AtomicInteger count = new AtomicInteger(0);

        WindowBucket(long windowStart) {
            this.windowStart = windowStart;
        }
    }
}
