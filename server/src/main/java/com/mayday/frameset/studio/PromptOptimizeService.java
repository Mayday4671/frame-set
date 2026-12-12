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
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.setting.SystemSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * AI 角色合成台提示词智能优化服务。
 * <p>读取管理后台「全局配置 → AI 提示词优化」中保存的厂家、接口地址、模型与密钥，
 * 结合参考图、素材说明、画风与神态草稿，生成可单独使用的中文生图提示词。</p>
 */
@Service
public class PromptOptimizeService {

    private static final Logger log = LoggerFactory.getLogger(PromptOptimizeService.class);

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(12);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(60);
    /** Anthropic Messages API 协议必填的 max_tokens 默认值 */
    private static final int ANTHROPIC_MAX_TOKENS = 8192;
    private static final int MAX_DATA_URL_CHARS = 1_800_000;
    private static final int MAX_TOTAL_DATA_URL_CHARS = 4_000_000;
    private static final Pattern DATA_URL_PATTERN =
            Pattern.compile("^data:(image/(?:png|jpeg|webp));base64,([A-Za-z0-9+/=\\r\\n]+)$");
    private static final Pattern CODE_FENCE_PATTERN =
            Pattern.compile("^```(?:[a-zA-Z0-9_-]+)?\\s*\\n([\\s\\S]*?)\\n```$");

    private static final Pattern IMAGE_DEPENDENCY = Pattern.compile(
            "参考图(?!案|样)|示例图|如图所示|(?:见|按)图(?:中|上|\\s*\\d|[一二三四])|原图(?!案|样)|底图|https?://"
                    + "|(?i:\\b(?:reference|input|source|attached|original)\\s+images?\\b)");

    private static final String SYSTEM_PROMPT = """
            把用户的草稿和提供的素材写成一份可直接用于文生图的中文提示词。最终生图模型只会收到这段文字，不会收到任何参考图或素材说明。
            素材编号仅用于理解输入。遇到“按照某张图”或“保留原图细节”一类要求，从实际可见画面或素材说明中提取细节，并改写成对成图的正向描述。正文不得出现参考图编号、图像链接、指向附件的话或要求上传图片的指令。

            描述同一位角色出现在同一幅画面中，将下列要素融合，并按需要分成自然段：
            - 人像与神态：具体描述可见的脸型轮廓、眉眼和五官比例、肤色与肤质、发型与发色、眼神与表情。使用可画出的外观文字，避免笼统地说保持同一张脸。
            - 服装与配饰：逐件说明服装的颜色、材质、版型、领口或袖型、内外叠穿、关键纹理与配饰。让衣料、褶皱和垂坠符合人物的动作和光线。
            - 姿势与构图：写清头部朝向和倾斜、目光、肩线与躯干扭转、重心、手臂及手指的位置和接触点、腿部弯曲及站位，以及相机视角、景别和人物在画面中的位置。人偶线稿只提供空间姿态，描述成图中的完整角色。
            - 场景、光线与画风：写出背景、环境氛围、光线方向、色调和目标画风。若有主图，描述其中实际要保留的场景、光线与未被其他槽位替换的元素。

            优先遵守用户明确指定的内容、画风和表情。人像素材负责外观，服装素材负责穿搭，姿势素材负责动作和构图；不要把各素材的背景、人物穿搭或动作混用。
            对没有提供或看不清的细节，使用草稿和素材说明；信息仍不足时可以做符合风格的合理创作，但不要把猜测当成对图片的观察，也不要凭空给出精确角度或来源人物的身份。
            只输出一份可直接粘贴的完整中文生图提示词正文。用清晰具体的视觉语言，避免空泛形容和重复，不要输出前言、分析过程、Markdown 或多个版本。""";

    private static final String TEST_SYSTEM_PROMPT = "你是 API 连通性测试助手，请用最简短的一句话回复。";

    private final SystemSettings settings;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public PromptOptimizeService(SystemSettings settings, ObjectMapper objectMapper) {
        this(settings, objectMapper, HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .proxy(buildEnvironmentAwareProxySelector())
                .build());
    }

    PromptOptimizeService(SystemSettings settings, ObjectMapper objectMapper, HttpClient httpClient) {
        this.settings = settings;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    /**
     * 调用后台配置的 AI 模型优化角色合成提示词。
     */
    public OptimizeResult optimize(OptimizeRequest request) {
        var config = settings.promptOptimizeConfig();
        if (!config.enabled()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "后台尚未开启 AI 提示词优化，请管理员前往「后台 → 全局配置」开启并配置服务商。");
        }
        if (config.apiKey() == null || config.apiKey().isBlank() || config.model() == null || config.model().isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "AI 提示词优化尚未配置模型或 API Key，请联系管理员在「后台 → 全局配置」中补齐。");
        }

        String provider = normalizeProvider(config.provider());
        String protocol = resolveProtocol(config.protocol(), provider);
        String model = SystemSettings.stripInvisibleWhitespace(config.model());
        String apiKey = SystemSettings.stripInvisibleWhitespace(config.apiKey());
        URI targetUri = resolveAndValidateEndpoint(provider, protocol, SystemSettings.stripInvisibleWhitespace(config.endpoint()), model);

        List<PreparedReference> refs = prepareReferences(request.references());
        boolean hasImages = refs.stream().anyMatch(ref -> ref.dataUrl() != null);
        try {
            if (hasImages) {
                String userPrompt = buildUserMessage(request, refs, true);
                UpstreamResponse visionAttempt = sendUpstream(provider, protocol, targetUri, model, apiKey, SYSTEM_PROMPT, userPrompt, refs, true);
                if (visionAttempt.status() >= 200 && visionAttempt.status() < 300) {
                    String visionText = tryExtractCleanText(protocol, visionAttempt.body());
                    if (visionText != null) {
                        return new OptimizeResult(requireStandalonePrompt(visionText), provider, model, true);
                    }
                    log.warn("Prompt optimize vision request returned HTTP {} with empty content for provider={} protocol={} model={} bodySnippet={}, falling back to text-only",
                            visionAttempt.status(), provider, protocol, model, snippetForLog(visionAttempt.body()));
                } else if (visionAttempt.status() == 400 || visionAttempt.status() == 404 || visionAttempt.status() == 422) {
                    // 部分纯文本模型或聚合路由不支持图片输入，降级为纯文本优化。
                    log.info("Prompt optimize vision request rejected with HTTP {} for provider={} protocol={} model={}, falling back to text-only",
                            visionAttempt.status(), provider, protocol, model);
                } else {
                    throw mapUpstreamError(visionAttempt.status(), visionAttempt.body());
                }
            }

            String textPrompt = buildUserMessage(request, refs, false);
            UpstreamResponse response = sendUpstream(provider, protocol, targetUri, model, apiKey, SYSTEM_PROMPT, textPrompt, refs, false);
            if (response.status() >= 200 && response.status() < 300) {
                String text = sanitizeOutput(extractText(protocol, response.body()));
                return new OptimizeResult(requireStandalonePrompt(text), provider, model, false);
            }
            throw mapUpstreamError(response.status(), response.body());
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "AI 优化请求被中断，请稍后重试。");
        } catch (IOException ex) {
            log.warn("Prompt optimize upstream IO failure for provider={} protocol={} model={}: {}", provider, protocol, model, ex.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "连接 AI 优化服务失败或超时，请检查后台接口地址与网络连通性。");
        }
    }

    /**
     * 供后台全局配置页使用的「测试连接」能力：支持用当前草稿参数（或已保存密钥）发起极简探活请求并测量耗时。
     */
    public TestResult testConnection(TestRequest request) {
        var saved = settings.promptOptimizeConfig();
        String provider = normalizeProvider(
                request.provider() != null && !request.provider().isBlank() ? request.provider() : saved.provider());
        String protocol = resolveProtocol(
                request.protocol() != null && !request.protocol().isBlank() ? request.protocol() : saved.protocol(),
                provider);
        String endpoint = request.endpoint() != null
                ? SystemSettings.stripInvisibleWhitespace(request.endpoint())
                : SystemSettings.stripInvisibleWhitespace(saved.endpoint());
        String model = SystemSettings.stripInvisibleWhitespace(
                request.model() != null && !request.model().isBlank() ? request.model() : saved.model());

        String candidateKey = SystemSettings.stripInvisibleWhitespace(request.apiKey());
        String savedKey = SystemSettings.stripInvisibleWhitespace(saved.apiKey());
        String apiKey;
        if (candidateKey.isBlank() || (!savedKey.isBlank() && candidateKey.equals(SystemSettings.maskSecret(savedKey)))) {
            apiKey = savedKey;
        } else {
            apiKey = candidateKey;
        }

        if (model.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先填写模型名称后再测试连接。");
        }
        if (apiKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先填写 API Key 后再测试连接。");
        }
        if ("custom".equals(provider) && endpoint.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "选择「自定义 OpenAI 兼容」时请填写接口地址（Base URL）。");
        }

        URI targetUri = resolveAndValidateEndpoint(provider, protocol, endpoint, model);
        long start = System.currentTimeMillis();
        try {
            UpstreamResponse response = sendUpstream(
                    provider,
                    protocol,
                    targetUri,
                    model,
                    apiKey,
                    TEST_SYSTEM_PROMPT,
                    "连接测试：请仅回复「连接正常」四个字。",
                    List.of(),
                    false);
            long latencyMs = Math.max(1L, System.currentTimeMillis() - start);
            if (response.status() >= 200 && response.status() < 300) {
                String text = sanitizeOutput(extractText(protocol, response.body()));
                String preview = text.length() > 60 ? text.substring(0, 60) + "…" : text;
                return new TestResult(true, latencyMs, provider, model, preview);
            }
            throw mapUpstreamError(response.status(), response.body());
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "连接测试被中断，请重试。");
        } catch (IOException ex) {
            log.warn("Prompt optimize test IO failure for provider={} protocol={} model={}: {}", provider, protocol, model, ex.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "无法连接到该接口地址，请检查域名、代理网络或接口路径是否正确。");
        }
    }

    private UpstreamResponse sendUpstream(
            String provider,
            String protocol,
            URI targetUri,
            String model,
            String apiKey,
            String systemPrompt,
            String userPrompt,
            List<PreparedReference> refs,
            boolean includeImages) throws IOException, InterruptedException {
        String payload = switch (protocol) {
            case "gemini_generate" -> buildGeminiPayload(systemPrompt, userPrompt, refs, includeImages);
            case "anthropic_messages" -> buildAnthropicPayload(model, systemPrompt, userPrompt, refs, includeImages);
            case "openai_responses" -> buildOpenAiResponsesPayload(model, systemPrompt, userPrompt, refs, includeImages);
            default -> buildOpenAiPayload(model, systemPrompt, userPrompt, refs, includeImages);
        };

        HttpRequest.Builder builder = HttpRequest.newBuilder(targetUri)
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("User-Agent", "FrameSet/1.0")
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8));

        switch (protocol) {
            case "gemini_generate" -> builder.header("x-goog-api-key", apiKey);
            case "anthropic_messages" -> {
                builder.header("x-api-key", apiKey);
                builder.header("anthropic-version", "2023-06-01");
            }
            default -> builder.header("Authorization", "Bearer " + apiKey);
        }
        if ("openrouter".equals(provider)
                || (targetUri.getHost() != null && targetUri.getHost().toLowerCase(Locale.ROOT).contains("openrouter.ai"))) {
            builder.header("HTTP-Referer", "https://frameset.local");
            builder.header("X-Title", "FrameSet");
        }

        HttpResponse<String> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        String responseBody = response.body();
        return new UpstreamResponse(response.statusCode(), responseBody == null ? "" : responseBody);
    }

    private String buildOpenAiPayload(String model, String systemPrompt, String userPrompt, List<PreparedReference> refs, boolean includeImages)
            throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("temperature", 0.35);

        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", systemPrompt));

        if (includeImages) {
            List<Map<String, Object>> parts = new ArrayList<>();
            parts.add(Map.of("type", "text", "text", userPrompt));
            for (int i = 0; i < refs.size(); i++) {
                PreparedReference ref = refs.get(i);
                if (ref.dataUrl() == null) continue;
                parts.add(Map.of("type", "text", "text", "【参考图 " + (i + 1) + " · " + ref.roleLabel() + "】" + ref.label()));
                parts.add(Map.of("type", "image_url", "image_url", Map.of("url", ref.dataUrl(), "detail", "low")));
            }
            messages.add(Map.of("role", "user", "content", parts));
        } else {
            messages.add(Map.of("role", "user", "content", userPrompt));
        }

        body.put("messages", messages);
        return objectMapper.writeValueAsString(body);
    }

    private String buildOpenAiResponsesPayload(String model, String systemPrompt, String userPrompt, List<PreparedReference> refs, boolean includeImages)
            throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("instructions", systemPrompt);
        body.put("temperature", 0.35);

        List<Map<String, Object>> content = new ArrayList<>();
        content.add(Map.of("type", "input_text", "text", userPrompt));
        if (includeImages) {
            for (int i = 0; i < refs.size(); i++) {
                PreparedReference ref = refs.get(i);
                if (ref.dataUrl() == null) continue;
                content.add(Map.of("type", "input_text", "text", "【参考图 " + (i + 1) + " · " + ref.roleLabel() + "】" + ref.label()));
                content.add(Map.of("type", "input_image", "image_url", ref.dataUrl(), "detail", "low"));
            }
        }
        body.put("input", List.of(Map.of("role", "user", "content", content)));
        return objectMapper.writeValueAsString(body);
    }

    private String buildGeminiPayload(String systemPrompt, String userPrompt, List<PreparedReference> refs, boolean includeImages)
            throws IOException {
        List<Map<String, Object>> parts = new ArrayList<>();
        parts.add(Map.of("text", userPrompt));
        if (includeImages) {
            for (int i = 0; i < refs.size(); i++) {
                PreparedReference ref = refs.get(i);
                if (ref.base64Data() == null) continue;
                parts.add(Map.of("text", "【参考图 " + (i + 1) + " · " + ref.roleLabel() + "】" + ref.label()));
                parts.add(Map.of("inlineData", Map.of("mimeType", ref.mimeType(), "data", ref.base64Data())));
            }
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))));
        body.put("contents", List.of(Map.of("role", "user", "parts", parts)));
        body.put("generationConfig", Map.of("temperature", 0.35));
        return objectMapper.writeValueAsString(body);
    }

    private String buildAnthropicPayload(String model, String systemPrompt, String userPrompt, List<PreparedReference> refs, boolean includeImages)
            throws IOException {
        List<Map<String, Object>> content = new ArrayList<>();
        content.add(Map.of("type", "text", "text", userPrompt));
        if (includeImages) {
            for (int i = 0; i < refs.size(); i++) {
                PreparedReference ref = refs.get(i);
                if (ref.base64Data() == null) continue;
                content.add(Map.of("type", "text", "text", "【参考图 " + (i + 1) + " · " + ref.roleLabel() + "】" + ref.label()));
                content.add(Map.of(
                        "type", "image",
                        "source", Map.of(
                                "type", "base64",
                                "media_type", ref.mimeType(),
                                "data", ref.base64Data()
                        )
                ));
            }
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("max_tokens", ANTHROPIC_MAX_TOKENS);
        body.put("temperature", 0.35);
        body.put("system", systemPrompt);
        body.put("messages", List.of(Map.of("role", "user", "content", content)));
        return objectMapper.writeValueAsString(body);
    }

    private String buildUserMessage(OptimizeRequest request, List<PreparedReference> refs, boolean includeImages) {
        StringBuilder sb = new StringBuilder();
        sb.append("请将以下内容改写为可以直接文生图的完整角色描述。\n");
        if (request.styleLabel() != null && !request.styleLabel().isBlank()) {
            sb.append("- 目标画风：").append(request.styleLabel().strip()).append('\n');
        }
        if (request.expressionLabel() != null && !request.expressionLabel().isBlank()) {
            sb.append("- 表情神态：").append(request.expressionLabel().strip()).append('\n');
        }
        if (!refs.isEmpty()) {
            sb.append("- 素材分工（编号仅用于区分输入）：\n");
            for (int i = 0; i < refs.size(); i++) {
                PreparedReference ref = refs.get(i);
                sb.append("  参考图 ").append(i + 1).append("（").append(ref.roleLabel()).append("）：")
                        .append(ref.label().isBlank() ? ref.roleLabel() : ref.label())
                        .append(includeImages && ref.dataUrl() != null ? "（附有图片）" : "（仅有文字信息）").append('\n');
                if (!ref.notes().isBlank()) sb.append("    素材说明：").append(ref.notes()).append('\n');
            }
        }
        sb.append("\n当前草稿提示词：\n").append(request.prompt().strip());
        return sb.toString();
    }

    private static String requireStandalonePrompt(String text) {
        if (IMAGE_DEPENDENCY.matcher(text).find()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI 优化结果仍引用图片，请重试或切换支持视觉的模型。");
        }
        return text;
    }

    private String tryExtractCleanText(String protocol, String responseBody) {
        try {
            String raw = extractTextRaw(protocol, responseBody);
            if (raw == null || raw.isBlank()) return null;
            return sanitizeOutput(raw);
        } catch (IOException | ResponseStatusException ignored) {
            return null;
        }
    }

    private static String snippetForLog(String body) {
        if (body == null || body.isBlank()) return "<empty>";
        String compact = body.replaceAll("\\s+", " ").strip();
        return compact.length() > 300 ? compact.substring(0, 300) + "..." : compact;
    }

    String extractText(String protocol, String responseBody) throws IOException {
        String text = extractTextRaw(protocol, responseBody);
        if (text == null || text.isBlank()) {
            log.warn("Prompt optimize upstream returned HTTP 200 with empty text for protocol={} bodySnippet={}",
                    protocol, snippetForLog(responseBody));
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI 优化服务未返回有效提示词内容，请稍后重试或切换其他模型。");
        }
        return text;
    }

    private String extractTextRaw(String protocol, String responseBody) throws IOException {
        JsonNode root = objectMapper.readTree(responseBody);
        return switch (protocol) {
            case "gemini", "gemini_generate" -> extractGeminiText(root);
            case "anthropic", "anthropic_messages" -> extractAnthropicText(root);
            case "openai_responses" -> extractOpenAiResponsesText(root);
            default -> extractOpenAiText(root);
        };
    }

    private static String extractOpenAiResponsesText(JsonNode root) {
        JsonNode direct = root.path("output_text");
        if (direct.isTextual() && !direct.asText().isBlank()) return direct.asText();
        JsonNode output = root.path("output");
        if (!output.isArray()) return "";
        StringBuilder sb = new StringBuilder();
        for (JsonNode item : output) {
            JsonNode content = item.path("content");
            if (!content.isArray()) continue;
            for (JsonNode part : content) {
                if (part.path("text").isTextual()) sb.append(part.path("text").asText());
            }
        }
        return sb.toString();
    }

    private static String extractOpenAiText(JsonNode root) {
        JsonNode message = root.path("choices").path(0).path("message");
        JsonNode content = message.path("content");
        if (content.isTextual()) return content.asText();
        if (content.isArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode part : content) {
                if (part.path("text").isTextual()) sb.append(part.path("text").asText());
            }
            return sb.toString();
        }
        return "";
    }

    private static String extractGeminiText(JsonNode root) {
        JsonNode parts = root.path("candidates").path(0).path("content").path("parts");
        if (!parts.isArray()) return "";
        StringBuilder sb = new StringBuilder();
        for (JsonNode part : parts) {
            if (part.path("text").isTextual()) sb.append(part.path("text").asText());
        }
        return sb.toString();
    }

    private static String extractAnthropicText(JsonNode root) {
        JsonNode content = root.path("content");
        if (!content.isArray()) return "";
        StringBuilder sb = new StringBuilder();
        for (JsonNode block : content) {
            if ("text".equals(block.path("type").asText()) && block.path("text").isTextual()) {
                sb.append(block.path("text").asText());
            }
        }
        return sb.toString();
    }

    static String sanitizeOutput(String raw) {
        String text = raw == null ? "" : raw.strip();
        Matcher fence = CODE_FENCE_PATTERN.matcher(text);
        if (fence.matches()) {
            text = fence.group(1).strip();
        }
        if (text.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI 优化结果为空，请重试。");
        }
        return text;
    }

    private ResponseStatusException mapUpstreamError(int status, String responseBody) {
        String upstreamMessage = extractUpstreamErrorMessage(responseBody);
        log.warn("Prompt optimize upstream returned HTTP {}", status);
        if (status == 403 && upstreamMessage.toLowerCase(Locale.ROOT).contains("model is not available in your region")) {
            return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "当前地区无法使用所选的提示词优化模型。");
        }
        String detailSuffix = upstreamMessage.isBlank() ? "" : "（上游返回：" + upstreamMessage + "）";
        if (status == 401 || status == 403) {
            return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "AI 优化服务鉴权或区域受限（HTTP " + status + "），请检查 API Key、模型权限或代理出口" + detailSuffix);
        }
        if (status == 429) {
            return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "AI 优化服务当前限流或额度不足，请稍后再试" + detailSuffix);
        }
        if (status == 404) {
            return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "AI 优化接口地址或模型不存在（HTTP 404），请检查后台配置" + detailSuffix);
        }
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                "AI 提示词优化失败（HTTP " + status + "），请稍后重试或检查模型配置" + detailSuffix);
    }

    private String extractUpstreamErrorMessage(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) return "";
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            String msg = root.path("error").path("message").asText("");
            String rawMeta = root.path("error").path("metadata").path("raw").asText("");
            if (msg.isBlank()) msg = root.path("message").asText("");
            if (!rawMeta.isBlank() && !msg.contains(rawMeta)) {
                msg = msg.isBlank() ? rawMeta : msg + " | " + rawMeta;
            }
            return msg.length() > 260 ? msg.substring(0, 260) : msg;
        } catch (IOException ignored) {
            return "";
        }
    }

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

    private List<PreparedReference> prepareReferences(List<ReferenceInput> inputs) {
        if (inputs == null || inputs.isEmpty()) return List.of();
        List<PreparedReference> result = new ArrayList<>();
        int totalChars = 0;
        for (ReferenceInput input : inputs) {
            if (input == null) continue;
            String role = input.role() == null ? "reference" : input.role().strip().toLowerCase(Locale.ROOT);
            String label = input.label() == null ? "" : input.label().strip();
            String notes = input.notes() == null ? "" : input.notes().strip();
            String dataUrl = null;
            String mimeType = null;
            String base64Data = null;

            if (input.dataUrl() != null && !input.dataUrl().isBlank()) {
                String candidate = input.dataUrl().strip();
                if (candidate.length() <= MAX_DATA_URL_CHARS && totalChars + candidate.length() <= MAX_TOTAL_DATA_URL_CHARS) {
                    Matcher m = DATA_URL_PATTERN.matcher(candidate);
                    if (m.matches()) {
                        mimeType = m.group(1);
                        base64Data = m.group(2).replaceAll("\\s+", "");
                        dataUrl = "data:" + mimeType + ";base64," + base64Data;
                        totalChars += dataUrl.length();
                    }
                }
            }
            result.add(new PreparedReference(role, roleLabel(role), label, notes, dataUrl, mimeType, base64Data));
        }
        return List.copyOf(result);
    }

    private static String roleLabel(String role) {
        return switch (role) {
            case "pose" -> "动作姿势参考";
            case "base" -> "主图底图";
            case "portrait" -> "人像颜值参考";
            case "costume" -> "服装穿搭参考";
            default -> "参考图";
        };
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
            // 100.64.0.0/10 (CGNAT) & 0.0.0.0/8 & 169.254.0.0/16 & 192.0.2.0/24
            if (b0 == 0 || (b0 == 100 && b1 >= 64 && b1 <= 127)) return true;
        } else if (bytes.length == 16) {
            // fc00::/7 (Unique Local Address)
            int b0 = bytes[0] & 0xFF;
            if ((b0 & 0xFE) == 0xFC) return true;
        }
        return false;
    }

    private record UpstreamResponse(int status, String body) {}

    private record PreparedReference(
            String role,
            String roleLabel,
            String label,
            String notes,
            String dataUrl,
            String mimeType,
            String base64Data) {}

    /** 前端提交的提示词优化请求参数 */
    public record OptimizeRequest(
            String prompt,
            String styleLabel,
            String expressionLabel,
            List<ReferenceInput> references) {}

    /** 单张参考图元信息与压缩后的 Data URL */
    public record ReferenceInput(
            String role,
            String label,
            String dataUrl,
            String notes) {}

    /** 优化结果响应体 */
    public record OptimizeResult(
            String optimizedPrompt,
            String provider,
            String model,
            boolean usedVision) {}

    /** 后台连接测试请求参数 */
    public record TestRequest(
            String provider,
            String protocol,
            String endpoint,
            String model,
            String apiKey) {}

    /** 后台连接测试响应结果 */
    public record TestResult(
            boolean ok,
            long latencyMs,
            String provider,
            String model,
            String preview) {}
}
