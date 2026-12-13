package com.mayday.frameset.studio;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.mayday.frameset.studio.PromptOptimizeService.PreparedReference;

/** 将已验证的文本和图片编码为不同模型协议的请求体，不负责传输与重试。 */
final class PromptPayloads {
    /** Anthropic Messages API 协议必填的 max_tokens 默认值 */
    private static final int ANTHROPIC_MAX_TOKENS = 8192;
    private final ObjectMapper objectMapper;

    PromptPayloads(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** 降级到纯文本时沿用同一协议，但不再发送图片数据。 */
    String encode(String protocol, String model, String systemPrompt, String userPrompt,
                  List<PreparedReference> refs, boolean includeImages) throws IOException {
        return switch (protocol) {
            case "gemini_generate" -> buildGeminiPayload(systemPrompt, userPrompt, refs, includeImages);
            case "anthropic_messages" -> buildAnthropicPayload(model, systemPrompt, userPrompt, refs, includeImages);
            case "openai_responses" -> buildOpenAiResponsesPayload(model, systemPrompt, userPrompt, refs, includeImages);
            default -> buildOpenAiPayload(model, systemPrompt, userPrompt, refs, includeImages);
        };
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
}
