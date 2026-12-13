package com.mayday.frameset.admin;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mayday.frameset.entity.AdminAuthGrantEntity;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 后台无状态双令牌管理组件。
 * <p>签发短期 JWT Access Token（默认 5 分钟）与可轮换的 HMAC Refresh Token（闲置 30 分钟失效），
 * 签名密钥和授权代次持久化在数据库中，并通过 15 秒宽限期兼容多标签页并发续期。</p>
 */
@Component
@DependsOnDatabaseInitialization
class AdminTokens {
    static final String CSRF_COOKIE = "FRAMESET_ADMIN_CSRF";

    private static final String ACCESS_COOKIE = "FRAMESET_ADMIN_ACCESS";
    private static final String REFRESH_COOKIE = "FRAMESET_ADMIN_REFRESH";
    private static final String TOKEN_PRINCIPAL = "frameset-admin";
    private static final String GRANT_ID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final Pattern ID_PATTERN = Pattern.compile(GRANT_ID);
    private static final Pattern REFRESH_PATTERN = Pattern.compile("(" + GRANT_ID + ")\\.([0-9]{1,18})\\.[A-Za-z0-9_-]{43}");
    private static final Duration REFRESH_LIFETIME = Duration.ofMinutes(30);
    private static final Duration REFRESH_GRACE = Duration.ofSeconds(15);
    private static final String HMAC = "HmacSHA256";

    private final AdminAuthGrantMapper grantMapper;
    private final Duration accessLifetime;
    private final boolean secure;
    private final SecretKey refreshKey;
    private final JwtEncoder encoder;
    private final NimbusJwtDecoder decoder;

    AdminTokens(AdminAuthKeyMapper keyMapper, AdminAuthGrantMapper grantMapper,
                @Value("${frameset.admin.access-token-seconds:300}") long accessSeconds,
                @Value("${server.servlet.session.cookie.secure}") boolean secure) {
        this.grantMapper = grantMapper;
        this.accessLifetime = Duration.ofSeconds(accessSeconds);
        if (accessSeconds < 1 || accessLifetime.compareTo(REFRESH_LIFETIME) >= 0) {
            throw new IllegalArgumentException("Admin access token lifetime must be positive and shorter than the refresh lifetime");
        }
        this.secure = secure;
        var keys = Objects.requireNonNull(keyMapper.selectById(1), "Admin auth keys are missing");
        var signingKey = new SecretKeySpec(keys.getSigningKey(), HMAC);
        this.refreshKey = new SecretKeySpec(keys.getRefreshKey(), HMAC);
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(signingKey));
        this.decoder = NimbusJwtDecoder.withSecretKey(signingKey).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(Duration.ZERO), new JwtIssuerValidator(TOKEN_PRINCIPAL),
                new JwtClaimValidator<List<String>>("aud", List.of(TOKEN_PRINCIPAL)::equals),
                new JwtClaimValidator<String>("sid", value -> value != null && ID_PATTERN.matcher(value).matches()),
                new JwtClaimValidator<String>("sub", value -> value != null && !value.isBlank()),
                new JwtClaimValidator<Instant>("exp", Objects::nonNull),
                new JwtClaimValidator<Instant>("iat", Objects::nonNull)));
    }

    /**
     * 登录成功后创建持久化授权记录并同时写入 Access/Refresh HttpOnly Cookie。
     */
    void login(String username, HttpServletResponse response) {
        Instant now = Instant.now();
        String id = UUID.randomUUID().toString();
        var grant = new AdminAuthGrantEntity();
        grant.setId(id);
        grant.setUsername(username);
        grant.setGeneration(0L);
        grant.setPreviousValidUntil(0L);
        grant.setExpiresAt(now.plus(REFRESH_LIFETIME).toEpochMilli());
        grantMapper.insert(grant);
        issue(id, username, 0, now, response);
    }

    /**
     * 定时清理已过期的后台刷新授权记录，每 15 分钟执行一次。
     */
    @Scheduled(initialDelay = 15, fixedDelay = 15, timeUnit = TimeUnit.MINUTES)
    void deleteExpiredGrants() {
        grantMapper.delete(Wrappers.<AdminAuthGrantEntity>lambdaQuery()
                .le(AdminAuthGrantEntity::getExpiresAt, Instant.now().toEpochMilli()));
    }

    /**
     * 校验请求中的 Access Token Cookie，并确认对应数据库授权未过期且管理员未被停用。
     */
    String authenticate(HttpServletRequest request) {
        Jwt access = readAccess(request);
        if (access == null) return null;
        return grantMapper.findActiveUsername(access.getClaimAsString("sid"), access.getSubject(),
                Instant.now().toEpochMilli());
    }

    /**
     * 使用 Refresh Token Cookie 续期并轮换代次；若请求落在 15 秒宽限期内则复用同一新代次。
     */
    @Transactional
    public boolean refresh(HttpServletRequest request, HttpServletResponse response) {
        RefreshToken token = readRefresh(request);
        if (token == null) return false;
        AdminAuthGrantMapper.Grant grant = grantMapper.lockGrant(token.id());
        Instant now = Instant.now();
        long nowMillis = now.toEpochMilli();
        if (grant == null || !grant.enabled()) return false;
        if (!grant.accepts(token.id(), token.generation(), nowMillis)) {
            // 检测到超出 15 秒并发宽限期的旧代次 Refresh Token 重放，主动吊销整条授权防止盗用持久化。
            if (token.generation() < grant.generation() && grant.previousValidUntil() <= nowMillis) {
                grantMapper.deleteById(token.id());
            }
            return false;
        }

        long generation = grant.generation();
        long previousValidUntil = grant.previousValidUntil();
        // 宽限期内的并发刷新返回同一代新令牌，避免前端多请求同时续期互相挤下线。
        if (previousValidUntil <= nowMillis) {
            generation++;
            previousValidUntil = now.plus(REFRESH_GRACE).toEpochMilli();
        }
        grantMapper.update(null, Wrappers.<AdminAuthGrantEntity>lambdaUpdate()
                .set(AdminAuthGrantEntity::getGeneration, generation)
                .set(AdminAuthGrantEntity::getPreviousValidUntil, previousValidUntil)
                .set(AdminAuthGrantEntity::getExpiresAt, now.plus(REFRESH_LIFETIME).toEpochMilli())
                .eq(AdminAuthGrantEntity::getId, token.id()));
        issue(token.id(), grant.username(), generation, now, response);
        return true;
    }

    /**
     * 退出登录：删除对应的数据库授权记录并立即令浏览器清除 Access/Refresh Cookie。
     */
    @Transactional
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        RefreshToken token = readRefresh(request);
        AdminAuthGrantMapper.Grant grant = token == null ? null : grantMapper.lockGrant(token.id());
        if (grant != null && grant.accepts(token.id(), token.generation(), Instant.now().toEpochMilli())) {
            grantMapper.deleteById(token.id());
        } else {
            Jwt access = readAccess(request);
            if (access != null) {
                grantMapper.delete(Wrappers.<AdminAuthGrantEntity>lambdaQuery()
                        .eq(AdminAuthGrantEntity::getId, access.getClaimAsString("sid"))
                        .eq(AdminAuthGrantEntity::getUsername, access.getSubject()));
            }
        }
        setCookie(response, ACCESS_COOKIE, "", Duration.ZERO);
        setCookie(response, REFRESH_COOKIE, "", Duration.ZERO);
    }

    private void issue(String grant, String username, long generation, Instant now, HttpServletResponse response) {
        var claims = JwtClaimsSet.builder().issuer(TOKEN_PRINCIPAL).audience(List.of(TOKEN_PRINCIPAL))
                .subject(username).claim("sid", grant).issuedAt(now).expiresAt(now.plus(accessLifetime)).build();
        String access = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        setCookie(response, ACCESS_COOKIE, access, accessLifetime);
        setCookie(response, REFRESH_COOKIE, refreshValue(grant, generation), REFRESH_LIFETIME);
    }

    private Jwt readAccess(HttpServletRequest request) {
        String value = readCookie(request, ACCESS_COOKIE);
        if (value == null || value.isEmpty()) return null;
        try {
            return decoder.decode(value);
        } catch (JwtException ex) {
            return null;
        }
    }

    private RefreshToken readRefresh(HttpServletRequest request) {
        String value = readCookie(request, REFRESH_COOKIE);
        if (value == null) return null;
        var parts = REFRESH_PATTERN.matcher(value);
        if (!parts.matches()) return null;
        String id = parts.group(1);
        long generation = Long.parseLong(parts.group(2));
        if (!MessageDigest.isEqual(value.getBytes(StandardCharsets.US_ASCII),
                refreshValue(id, generation).getBytes(StandardCharsets.US_ASCII))) return null;
        return new RefreshToken(id, generation);
    }

    // 使用独立密钥按 grantId + generation 确定性派生刷新令牌，无需明文落库即可兼容并发续期。
    private String refreshValue(String id, long generation) {
        String prefix = id + "." + generation;
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(refreshKey);
            return prefix + "." + Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(prefix.getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Could not authenticate admin refresh token", ex);
        }
    }

    private static String readCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        return cookies == null ? null : Arrays.stream(cookies).filter(cookie -> name.equals(cookie.getName()))
                .map(Cookie::getValue).findFirst().orElse(null);
    }

    private void setCookie(HttpServletResponse response, String name, String value, Duration maxAge) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(name, value)
                .path("/").httpOnly(true).secure(secure).sameSite("Lax").maxAge(maxAge).build().toString());
    }

    /** 刷新令牌中的授权标识与轮换代次。 */
    private record RefreshToken(String id, long generation) { }
}
