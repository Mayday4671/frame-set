package com.mayday.frameset.studio;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
    private final PromptPayloads payloads;

    @Autowired
    public PromptOptimizeService(SystemSettings settings, ObjectMapper objectMapper) {
        this(settings, objectMapper, HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .proxy(StudioNetwork.buildEnvironmentAwareProxySelector())
                .build());
    }

    PromptOptimizeService(SystemSettings settings, ObjectMapper objectMapper, HttpClient httpClient) {
        this.settings = settings;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        this.payloads = new PromptPayloads(objectMapper);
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

        String provider = StudioNetwork.normalizeProvider(config.provider());
        String protocol = StudioNetwork.resolveProtocol(config.protocol(), provider);
        String model = SystemSettings.stripInvisibleWhitespace(config.model());
        String apiKey = SystemSettings.stripInvisibleWhitespace(config.apiKey());
        URI targetUri = StudioNetwork.resolveAndValidateEndpoint(provider, protocol, SystemSettings.stripInvisibleWhitespace(config.endpoint()), model);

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
                    log.warn("Prompt optimize vision request returned HTTP {} with empty content for provider={} protocol={} model={}, falling back to text-only",
                            visionAttempt.status(), provider, protocol, model);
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
        String provider = StudioNetwork.normalizeProvider(
                request.provider() != null && !request.provider().isBlank() ? request.provider() : saved.provider());
        String protocol = StudioNetwork.resolveProtocol(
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

        URI targetUri = StudioNetwork.resolveAndValidateEndpoint(provider, protocol, endpoint, model);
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
        String payload = payloads.encode(protocol, model, systemPrompt, userPrompt, refs, includeImages);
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

    /** 按协议提取有效的优化结果，空内容不能作为成功返回。 */
    String extractText(String protocol, String responseBody) throws IOException {
        String text = extractTextRaw(protocol, responseBody);
        if (text == null || text.isBlank()) {
            log.warn("Prompt optimize upstream returned HTTP 200 with empty text for protocol={}", protocol);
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
        log.warn("Prompt optimize upstream returned HTTP {}", status);
        if (status == 403 && extractUpstreamErrorMessage(responseBody).toLowerCase(Locale.ROOT).contains("model is not available in your region")) {
            return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "当前地区无法使用所选的提示词优化模型。");
        }
        // 服务商可能回显鉴权头、内部地址或提示词，仅返回本地定义的处理建议。
        if (status == 401 || status == 403) {
            return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "AI 优化服务鉴权或区域受限（HTTP " + status + "），请检查 API Key、模型权限或代理出口");
        }
        if (status == 429) {
            return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "AI 优化服务当前限流或额度不足，请稍后再试");
        }
        if (status == 404) {
            return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "AI 优化接口地址或模型不存在（HTTP 404），请检查后台配置");
        }
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                "AI 提示词优化失败（HTTP " + status + "），请稍后重试或检查模型配置");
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

    /** 优化接口的状态码与原始响应，仅限内部解析。 */
    private record UpstreamResponse(int status, String body) {}

    /** 通过校验并按角色整理后的参考输入。 */
    record PreparedReference(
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
