package com.mayday.frameset.studio;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ProxySelector;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.setting.StudioImageSettings;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.apache.hc.core5.util.Timeout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class AdminStudioImageRelay {
    private static final Logger log = LoggerFactory.getLogger(AdminStudioImageRelay.class);
    private static final int MAX_BYTES = 64 * 1024 * 1024;
    private static final int MAX_ERROR_BYTES = 16 * 1024;
    private static final int MAX_ERROR_CHARS = 600;
    private static final String GENERIC_ERROR = "生图服务商拒绝了请求，请检查全局配置与服务商状态。";
    private static final String REDACTED = "[已隐藏]";
    private static final Pattern CREDENTIAL_VALUE = Pattern.compile(
            "(?i)(\\b(?:bearer\\s+|(?:api[-_ ]?key|authorization)\\s*[:=]\\s*[\"']?(?:bearer\\s+)?))[^\\s\"',;<>]+"
                    + "|\\b(?:sk-|AIza)[a-z0-9_.*-]{5,}");
    private static final Set<String> OFFICIAL_HOSTS = Set.of("api.openai.com", "generativelanguage.googleapis.com",
            "dashscope.aliyuncs.com", "ark.cn-beijing.volces.com", "api.pixai.art");
    private final ObjectMapper json;
    private final StudioImageSettings settings;
    private final CloseableHttpClient officialClient = clientBuilder().setProxySelector(ProxySelector.getDefault()).build();
    private final CloseableHttpClient directClient = clientBuilder()
            .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                    .setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(Timeout.ofSeconds(10)).build())
                    .setDnsResolver(new PublicDnsResolver()).build())
            .build();

    AdminStudioImageRelay(ObjectMapper json, StudioImageSettings settings) {
        // 高清图可放在单个 Base64 字段中。只放宽生图响应的字符串限制，仍按总字节数限流。
        this.json = json.copy();
        var factory = this.json.getFactory();
        factory.setStreamReadConstraints(factory.streamReadConstraints().rebuild().maxStringLength(MAX_BYTES).build());
        this.settings = settings;
    }

    @PreDestroy
    void close() throws IOException {
        try {
            officialClient.close();
        } finally {
            directClient.close();
        }
    }

    private static HttpClientBuilder clientBuilder() {
        return HttpClients.custom().disableRedirectHandling().disableAutomaticRetries().disableCookieManagement()
                .setDefaultRequestConfig(RequestConfig.custom().setResponseTimeout(Timeout.ofSeconds(180)).build());
    }

    JsonNode relay(String provider, String address, String method, String type, HttpServletRequest incoming) {
        var credential = settings.get(provider);
        URI target = permittedTarget(provider, credential.endpoint(), address, method);
        var request = new HttpUriRequestBase(method, target);
        request.setHeader("Accept", "application/json");
        String key = credential.apiKey();
        request.setHeader(provider.equals("gemini") ? "x-goog-api-key" : "Authorization",
                provider.equals("gemini") ? key : "Bearer " + key);
        try {
            if ("POST".equals(method)) {
                ContentType contentType = providerContentType(provider, target, type);
                if (incoming.getContentLengthLong() > MAX_BYTES) throw tooLarge();
                byte[] bytes = incoming.getInputStream().readNBytes(MAX_BYTES + 1);
                if (bytes.length > MAX_BYTES) throw tooLarge();
                if (bytes.length == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "生图请求缺少内容。");
                request.setEntity(new ByteArrayEntity(bytes, contentType));
            }
            // Only official hosts can use the system proxy. Custom hosts use validated DNS results directly.
            var client = OFFICIAL_HOSTS.contains(target.getHost()) && target.getPort() == -1 ? officialClient : directClient;
            return client.execute(request, response -> {
                int status = response.getCode();
                if (status < 200 || status >= 300) {
                    HttpStatusCode code = status >= 400 && status <= 599 ? HttpStatusCode.valueOf(status) : HttpStatus.BAD_GATEWAY;
                    throw new ResponseStatusException(code, upstreamErrorDetail(response.getEntity(), key));
                }
                var entity = response.getEntity();
                if (entity == null) throw badGateway("生图服务返回了空响应。");
                if (entity.getContentLength() > MAX_BYTES) throw badGateway("生图响应超过 64 MiB。");
                try (var stream = entity.getContent()) {
                    byte[] bytes = stream.readNBytes(MAX_BYTES + 1);
                    if (bytes.length > MAX_BYTES) throw badGateway("生图响应超过 64 MiB。");
                    if (bytes.length == 0) throw badGateway("生图服务返回了空响应。");
                    JsonNode payload = json.readTree(bytes);
                    if (payload == null || !payload.isObject()) throw badGateway("生图服务返回的数据格式异常。");
                    if (containsCredential(payload, key)) throw badGateway("生图响应包含敏感信息，已拦截。");
                    return payload;
                }
            });
        } catch (SocketTimeoutException ex) {
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "等待生图服务响应超时。");
        } catch (JsonProcessingException ex) {
            throw badGateway("生图服务返回的数据格式异常。");
        } catch (IOException ex) {
            log.warn("Image relay I/O failure for provider={}: {}", provider, ex.getClass().getSimpleName());
            throw badGateway("与生图服务通信失败。");
        }
    }

    private String upstreamErrorDetail(HttpEntity entity, String key) {
        if (entity == null || entity.getContentLength() > MAX_ERROR_BYTES) return GENERIC_ERROR;
        try (var stream = entity.getContent()) {
            byte[] bytes = stream.readNBytes(MAX_ERROR_BYTES + 1);
            if (bytes.length > MAX_ERROR_BYTES) return GENERIC_ERROR;
            JsonNode payload = json.readTree(bytes);
            if (payload == null || !payload.isObject()) return GENERIC_ERROR;
            JsonNode error = payload.path("error");
            for (var field : Arrays.asList(error.path("message"), payload.path("message"), payload.path("msg"),
                    payload.path("detail"), error)) {
                if (field.isTextual() && !field.textValue().isBlank()) {
                    String encodedKey = URLEncoder.encode(key, StandardCharsets.UTF_8);
                    String detail = field.textValue().strip().replace(encodedKey, REDACTED).replace(key, REDACTED);
                    detail = CREDENTIAL_VALUE.matcher(detail).replaceAll("$1" + REDACTED);
                    int length = detail.codePointCount(0, detail.length());
                    return length <= MAX_ERROR_CHARS ? detail
                            : detail.substring(0, detail.offsetByCodePoints(0, MAX_ERROR_CHARS)) + "…";
                }
            }
        } catch (IOException ignored) {
            // Preserve the provider's status when its error body is unreadable.
        }
        return GENERIC_ERROR;
    }

    static URI permittedTarget(String provider, String endpoint, String address, String method) {
        // The relative suffix is the only caller-controlled part of the upstream URL.
        boolean post = "POST".equals(method);
        boolean get = "GET".equals(method);
        if (address == null || (!post && !get)) throw forbidden();
        if (post && "pixai".equals(provider) && address.equals(endpoint.replaceFirst("/v2$", "") + "/v1/media/upload")) {
            return URI.create(address);
        }
        if (!address.startsWith(endpoint + '/')) throw forbidden();
        String path = address.substring(endpoint.length());
        boolean allowed = switch (provider) {
            case "openai" -> post && path.matches("/images/(?:edits|generations)");
            case "gemini" -> post && path.matches("/models/[a-zA-Z0-9_.-]+:generateContent");
            case "qwen" -> post && path.equals("/services/aigc/multimodal-generation/generation");
            case "doubao" -> post && path.equals("/images/generations");
            case "pixai" -> post ? path.equals("/image/create") : path.matches("/task/[a-zA-Z0-9_-]+");
            default -> false;
        };
        if (!allowed) throw forbidden();
        return URI.create(endpoint + path);
    }

    private static ContentType providerContentType(String provider, URI target, String type) {
        if (type != null && type.matches("[\\x20-\\x7E]{1,256}")) {
            try {
                ContentType parsed = ContentType.parse(type);
                String mime = parsed.getMimeType().toLowerCase(Locale.ROOT);
                if (mime.equals("application/json")
                        || (provider.equals("openai") && mime.equals("multipart/form-data") && parsed.getParameter("boundary") != null)
                        || (provider.equals("pixai") && target.getPath().endsWith("/v1/media/upload")
                            && Set.of("image/png", "image/jpeg", "image/webp").contains(mime))) return parsed;
            } catch (IllegalArgumentException ignored) {
                // Return the same response for malformed and unsupported content types.
            }
        }
        throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "生图请求格式不受支持。");
    }

    private static boolean containsCredential(JsonNode node, String key) {
        if (node.isTextual()) return node.textValue().contains(key);
        var fields = node.fields();
        while (fields.hasNext()) if (fields.next().getKey().contains(key)) return true;
        for (var child : node) if (containsCredential(child, key)) return true;
        return false;
    }

    private static ResponseStatusException badGateway(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, reason);
    }

    private static ResponseStatusException forbidden() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "请求与已保存的服务商接口配置不匹配。");
    }

    private static ResponseStatusException tooLarge() {
        return new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "生图请求超过 64 MiB。");
    }

    private static class PublicDnsResolver implements DnsResolver {
        @Override
        public InetAddress[] resolve(String host) throws UnknownHostException {
            var addresses = InetAddress.getAllByName(host);
            if (Arrays.stream(addresses).anyMatch(address -> !isPublic(address))) throw new UnknownHostException();
            return addresses;
        }

        private static boolean isPublic(InetAddress address) {
            if (PromptOptimizeService.isBlockedAddress(address)) return false;
            byte[] bytes = address.getAddress();
            if (bytes.length == 16) {
                return (bytes[0] & 0xe0) == 0x20 && !(bytes[0] == 0x20 && bytes[1] == 0x02);
            }
            return (bytes[0] & 0xff) < 224;
        }

        @Override
        public String resolveCanonicalHostname(String host) {
            return host;
        }
    }
}
