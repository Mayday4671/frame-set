package com.mayday.frameset.studio;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 合成台的代理选择、服务商接口路由与公网地址校验，不持有调用凭据。 */
final class StudioNetwork {
    private StudioNetwork() {}

    /**
     * 构造兼容 HTTPS_PROXY / HTTP_PROXY / NO_PROXY 环境变量与 JVM 默认代理的 ProxySelector，
     * 解决 Java HttpClient 默认忽略系统/环境变量代理导致直连海外 AI 接口受限的问题。
     */
    static ProxySelector buildEnvironmentAwareProxySelector() {
        Proxy httpsProxy = parseEnvProxy(firstNonBlank(System.getenv("HTTPS_PROXY"), System.getenv("https_proxy")));
        Proxy httpProxy = parseEnvProxy(firstNonBlank(System.getenv("HTTP_PROXY"), System.getenv("http_proxy")));
        String noProxyRaw = firstNonBlank(System.getenv("NO_PROXY"), System.getenv("no_proxy"));
        List<String> noProxyRules = noProxyRaw.isBlank()
                ? List.of()
                : List.of(noProxyRaw.split(",")).stream().map(String::strip).filter(s -> !s.isBlank()).toList();
        ProxySelector fallback = ProxySelector.getDefault();

        return new ProxySelector() {
            @Override
            public List<Proxy> select(URI uri) {
                if (uri != null && uri.getHost() != null && !matchesNoProxy(uri.getHost(), noProxyRules)) {
                    String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
                    if ("https".equals(scheme) && httpsProxy != null) return List.of(httpsProxy);
                    if ("http".equals(scheme) && httpProxy != null) return List.of(httpProxy);
                    if ("https".equals(scheme) && httpProxy != null) return List.of(httpProxy);
                }
                return fallback != null ? fallback.select(uri) : List.of(Proxy.NO_PROXY);
            }

            @Override
            public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
                if (fallback != null) fallback.connectFailed(uri, sa, ioe);
            }
        };
    }

    static Proxy parseEnvProxy(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String candidate = raw.strip();
        if (!candidate.contains("://")) candidate = "http://" + candidate;
        try {
            URI uri = URI.create(candidate);
            if (uri.getHost() == null || uri.getHost().isBlank()) return null;
            String scheme = uri.getScheme() == null ? "http" : uri.getScheme().toLowerCase(Locale.ROOT);
            int port = uri.getPort() > 0 ? uri.getPort() : ("socks5".equals(scheme) || "socks".equals(scheme) ? 1080 : 80);
            Proxy.Type type = scheme.startsWith("socks") ? Proxy.Type.SOCKS : Proxy.Type.HTTP;
            return new Proxy(type, new InetSocketAddress(uri.getHost(), port));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static boolean matchesNoProxy(String host, List<String> rules) {
        String lowerHost = host.toLowerCase(Locale.ROOT);
        for (String rule : rules) {
            String r = rule.toLowerCase(Locale.ROOT);
            if ("*".equals(r) || lowerHost.equals(r)) return true;
            String suffix = r.startsWith(".") ? r : "." + r;
            if (lowerHost.endsWith(suffix)) return true;
        }
        return false;
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a;
        return b == null ? "" : b;
    }

    static String normalizeProvider(String raw) {
        String value = raw == null ? "openai" : raw.strip().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "openrouter", "gemini", "qwen", "doubao", "anthropic", "custom", "openai" -> value;
            default -> "openai";
        };
    }

    static String defaultEndpoint(String provider) {
        return switch (provider) {
            case "openrouter" -> "https://openrouter.ai/api/v1";
            case "gemini" -> "https://generativelanguage.googleapis.com/v1beta";
            case "qwen" -> "https://dashscope.aliyuncs.com/compatible-mode/v1";
            case "doubao" -> "https://ark.cn-beijing.volces.com/api/v3";
            case "anthropic" -> "https://api.anthropic.com/v1";
            default -> "https://api.openai.com/v1";
        };
    }

    static String resolveProtocol(String rawProtocol, String provider) {
        if (rawProtocol != null && !rawProtocol.isBlank()) {
            String normalized = rawProtocol.strip().toLowerCase(Locale.ROOT);
            return switch (normalized) {
                case "openai_chat", "openai_responses", "anthropic_messages", "gemini_generate" -> normalized;
                default -> defaultProtocolForProvider(provider);
            };
        }
        return defaultProtocolForProvider(provider);
    }

    static String defaultProtocolForProvider(String provider) {
        return switch (normalizeProvider(provider)) {
            case "gemini" -> "gemini_generate";
            case "anthropic" -> "anthropic_messages";
            default -> "openai_chat";
        };
    }

    /**
     * 解析目标上游 URL 并执行严格 SSRF 防护校验（仅允许公网 HTTPS 地址）。
     */
    static URI resolveAndValidateEndpoint(String provider, String protocol, String customEndpoint, String model) {
        String base = (customEndpoint == null || customEndpoint.isBlank())
                ? defaultEndpoint(provider)
                : customEndpoint.strip();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }

        final URI baseUri;
        try {
            baseUri = URI.create(base);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "后台配置的 AI 接口地址格式无效。");
        }
        validatePublicHttpsUri(baseUri);

        String path = baseUri.getPath() == null ? "" : baseUri.getPath();
        String fullUrl = switch (protocol) {
            case "gemini_generate" -> {
                if (path.endsWith(":generateContent")) yield base;
                String cleanModel = model.startsWith("models/") ? model.substring("models/".length()) : model;
                String encodedModel = URLEncoder.encode(cleanModel, StandardCharsets.UTF_8);
                if (path.isEmpty() || "/".equals(path)) yield base + "/v1beta/models/" + encodedModel + ":generateContent";
                yield base + "/models/" + encodedModel + ":generateContent";
            }
            case "anthropic_messages" -> {
                if (path.endsWith("/messages")) yield base;
                if (path.isEmpty() || "/".equals(path)) yield base + "/v1/messages";
                yield base + "/messages";
            }
            case "openai_responses" -> {
                if (path.endsWith("/responses")) yield base;
                if (path.isEmpty() || "/".equals(path)) yield base + "/v1/responses";
                yield base + "/responses";
            }
            default -> {
                if (path.endsWith("/chat/completions")) yield base;
                if (path.isEmpty() || "/".equals(path)) yield base + "/v1/chat/completions";
                yield base + "/chat/completions";
            }
        };

        URI resolved = URI.create(fullUrl);
        validatePublicHttpsUri(resolved);
        return resolved;
    }

    static void validatePublicHttpsUri(URI uri) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme())
                || uri.getHost() == null || uri.getHost().isBlank()
                || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "AI 接口地址必须为合法的公网 HTTPS 地址。");
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if ("localhost".equals(host) || host.endsWith(".localhost")
                || host.endsWith(".local") || host.endsWith(".internal")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "禁止将 AI 接口地址指向本地或内网域名。");
        }
        try {
            // 同一域名可能同时返回多个地址，任一结果落入内网都拒绝整次请求。
            for (InetAddress addr : InetAddress.getAllByName(host)) {
                if (isBlockedAddress(addr)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "禁止将 AI 接口地址指向回环、内网或保留 IP 段。");
                }
            }
        } catch (UnknownHostException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "无法解析后台配置的 AI 接口域名，请检查配置。");
        }
    }

    static boolean isBlockedAddress(InetAddress addr) {
        if (addr.isAnyLocalAddress()
                || addr.isLoopbackAddress()
                || addr.isLinkLocalAddress()
                || addr.isSiteLocalAddress()
                || addr.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = addr.getAddress();
        if (bytes.length == 4) {
            int b0 = bytes[0] & 0xFF;
            int b1 = bytes[1] & 0xFF;
            // 拦截 100.64.0.0/10（运营商级 NAT）与 0.0.0.0/8 保留网段
            if (b0 == 0 || (b0 == 100 && b1 >= 64 && b1 <= 127)) return true;
        } else if (bytes.length == 16) {
            // 拦截 IPv6 fc00::/7（唯一本地地址 ULA）
            int b0 = bytes[0] & 0xFF;
            if ((b0 & 0xFE) == 0xFC) return true;
        }
        return false;
    }
}
