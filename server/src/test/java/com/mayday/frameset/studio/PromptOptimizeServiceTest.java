package com.mayday.frameset.studio;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Flow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.setting.SystemSettings;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AI 提示词优化服务单元测试：验证关闭拦截、SSRF 防护、多服务商响应解析与视觉降级重试。
 */
class PromptOptimizeServiceTest {

    private static final String PNG = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+ip1sAAAAASUVORK5CYII=";
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void rejectsWhenFeatureIsDisabledInAdminSettings() {
        var settings = mock(SystemSettings.class);
        when(settings.promptOptimizeConfig()).thenReturn(
                new SystemSettings.PromptOptimizeConfig(false, "openai", "openai_chat", "", "gpt-4o-mini", "sk-test"));
        var service = new PromptOptimizeService(settings, objectMapper, mock(HttpClient.class));

        assertThatThrownBy(() -> service.optimize(new PromptOptimizeService.OptimizeRequest("草稿", "写实人像", "自然重绘", List.of())))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    @Test
    void blocksLoopbackAndPrivateEndpointsForSsrfProtection() throws Exception {
        assertThat(StudioNetwork.isBlockedAddress(InetAddress.getByName("127.0.0.1"))).isTrue();
        assertThat(StudioNetwork.isBlockedAddress(InetAddress.getByName("10.0.0.8"))).isTrue();
        assertThat(StudioNetwork.isBlockedAddress(InetAddress.getByName("192.168.1.5"))).isTrue();
        assertThat(StudioNetwork.isBlockedAddress(InetAddress.getByName("100.64.0.1"))).isTrue();
        assertThat(StudioNetwork.isBlockedAddress(InetAddress.getByName("1.1.1.1"))).isFalse();

        assertThatThrownBy(() -> StudioNetwork.validatePublicHttpsUri(URI.create("https://localhost/v1")))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> StudioNetwork.validatePublicHttpsUri(URI.create("http://api.openai.com/v1")))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void stripsMarkdownCodeFencesAndExtractsProviderOutputs() throws Exception {
        var service = new PromptOptimizeService(mock(SystemSettings.class), objectMapper, mock(HttpClient.class));

        String openAiJson = """
                {"choices":[{"message":{"content":"```text\\n优化后的高清写实提示词\\n```"}}]}
                """;
        assertThat(PromptOptimizeService.sanitizeOutput(service.extractText("openai", openAiJson)))
                .isEqualTo("优化后的高清写实提示词");

        String geminiJson = """
                {"candidates":[{"content":{"parts":[{"text":"Gemini 优化后的提示词"}]}}]}
                """;
        assertThat(PromptOptimizeService.sanitizeOutput(service.extractText("gemini", geminiJson)))
                .isEqualTo("Gemini 优化后的提示词");

        String anthropicJson = """
                {"content":[{"type":"text","text":"Claude 优化后的提示词"}]}
                """;
        assertThat(PromptOptimizeService.sanitizeOutput(service.extractText("anthropic_messages", anthropicJson)))
                .isEqualTo("Claude 优化后的提示词");

        String responsesJson = """
                {"output":[{"type":"message","content":[{"type":"output_text","text":"Responses API 优化后的提示词"}]}]}
                """;
        assertThat(PromptOptimizeService.sanitizeOutput(service.extractText("openai_responses", responsesJson)))
                .isEqualTo("Responses API 优化后的提示词");

        assertThat(StudioNetwork.resolveAndValidateEndpoint("custom", "openai_responses", "https://1.1.1.1/v1", "gpt-5").toString())
                .isEqualTo("https://1.1.1.1/v1/responses");
        assertThat(StudioNetwork.resolveAndValidateEndpoint("custom", "anthropic_messages", "https://1.1.1.1/v1", "claude-sonnet-4-5").toString())
                .isEqualTo("https://1.1.1.1/v1/messages");
    }

    @Test
    @SuppressWarnings("unchecked")
    void hidesUpstreamCredentialsAndPrivatePaths() throws Exception {
        var settings = mock(SystemSettings.class);
        when(settings.promptOptimizeConfig()).thenReturn(
                new SystemSettings.PromptOptimizeConfig(true, "openrouter", "openai_chat", "https://1.1.1.1/v1", "model", "sk-test"));
        var client = mock(HttpClient.class);
        HttpResponse<String> refused = mock(HttpResponse.class);
        when(refused.statusCode()).thenReturn(401);
        when(refused.body()).thenReturn("""
                {"error":{"message":"Authorization: Bearer private-token","metadata":{"raw":"/private/trace"}}}
                """);
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(refused);
        var service = new PromptOptimizeService(settings, objectMapper, client);
        var request = new PromptOptimizeService.OptimizeRequest("草稿", "摄影", "自然", List.of());
        assertThatThrownBy(() -> service.optimize(request))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex ->
                        assertThat(ex.getReason()).contains("HTTP 401").doesNotContain("private-token", "/private/trace", "Bearer"));
        verify(client).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void explainsRegionRestrictionWithoutExposingUpstreamMetadata() throws Exception {
        var settings = mock(SystemSettings.class);
        when(settings.promptOptimizeConfig()).thenReturn(
                new SystemSettings.PromptOptimizeConfig(true, "openrouter", "openai_chat", "https://1.1.1.1/v1", "model", "sk-test"));
        var client = mock(HttpClient.class);
        HttpResponse<String> refused = mock(HttpResponse.class);
        when(refused.statusCode()).thenReturn(403);
        when(refused.body()).thenReturn("""
                {"error":{"message":"Provider returned error","metadata":{"raw":"This model is not available in your region. Request ID abc"}}}
                """);
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(refused);
        var service = new PromptOptimizeService(settings, objectMapper, client);
        var request = new PromptOptimizeService.OptimizeRequest("草稿", "摄影", "自然", List.of());
        assertThatThrownBy(() -> service.optimize(request))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo("当前地区无法使用所选的提示词优化模型。"));
        verify(client).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void fallsBackToTextOnlyWhenUpstreamRejectsVisionPayload() throws Exception {
        var settings = mock(SystemSettings.class);
        when(settings.promptOptimizeConfig()).thenReturn(
                new SystemSettings.PromptOptimizeConfig(true, "openai", "openai_chat", "https://1.1.1.1/v1", "text-only-model", "sk-secret"));

        var httpClient = mock(HttpClient.class);
        HttpResponse<String> badVision = mock(HttpResponse.class);
        when(badVision.statusCode()).thenReturn(400);
        when(badVision.body()).thenReturn("{\"error\":{\"message\":\"model does not support image_url\"}}");

        HttpResponse<String> goodText = mock(HttpResponse.class);
        when(goodText.statusCode()).thenReturn(200);
        when(goodText.body()).thenReturn("{\"choices\":[{\"message\":{\"content\":\"案例标题：暮色中的剪影\\n纯文本降级优化结果\"}}]}");

        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(badVision)
                .thenReturn(goodText);

        var service = new PromptOptimizeService(settings, objectMapper, httpClient);
        var result = service.optimize(new PromptOptimizeService.OptimizeRequest(
                "原始草稿", "写实人像", "自然重绘",
                List.of(new PromptOptimizeService.ReferenceInput("pose", "单膝跪", PNG, "左膝着地")), true
        ));

        var requests = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, times(2)).send(requests.capture(), any(HttpResponse.BodyHandler.class));
        var text = readBody(requests.getAllValues().get(1)).at("/messages/1/content");
        assertThat(text.isTextual()).isTrue();
        assertThat(text.asText()).contains("左膝着地", "仅有文字信息").doesNotContain("附有图片");
        assertThat(result.usedVision()).isFalse();
        assertThat(result.optimizedPrompt()).isEqualTo("纯文本降级优化结果");
        assertThat(result.caseTitle()).isEqualTo("暮色中的剪影");
        assertThat(readBody(requests.getAllValues().get(1)).at("/messages/0/content").asText()).contains("案例标题");
    }

    @Test
    @SuppressWarnings("unchecked")
    void fallsBackToTextOnlyWhenVisionReturnsEmptyContent() throws Exception {
        var settings = mock(SystemSettings.class);
        when(settings.promptOptimizeConfig()).thenReturn(
                new SystemSettings.PromptOptimizeConfig(true, "openrouter", "openai_chat", "https://1.1.1.1/v1", "meta/muse-ember-1.1:free", "sk-secret"));

        var httpClient = mock(HttpClient.class);
        HttpResponse<String> emptyVision = mock(HttpResponse.class);
        when(emptyVision.statusCode()).thenReturn(200);
        when(emptyVision.body()).thenReturn("{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"\"}}]}");

        HttpResponse<String> goodText = mock(HttpResponse.class);
        when(goodText.statusCode()).thenReturn(200);
        when(goodText.body()).thenReturn("{\"choices\":[{\"message\":{\"content\":\"视觉空响应后降级文本优化结果\"}}]}");

        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(emptyVision)
                .thenReturn(goodText);

        var service = new PromptOptimizeService(settings, objectMapper, httpClient);
        var result = service.optimize(new PromptOptimizeService.OptimizeRequest(
                "原始草稿", "写实人像", "自然重绘",
                List.of(new PromptOptimizeService.ReferenceInput("pose", "单膝跪", PNG, null))
        ));

        verify(httpClient, times(2)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        assertThat(result.usedVision()).isFalse();
        assertThat(result.optimizedPrompt()).isEqualTo("视觉空响应后降级文本优化结果");
        assertThat(result.caseTitle()).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void combinesThreeImagesIntoAStandalonePromptAndRejectsImageReferencesInOutput() throws Exception {
        var settings = mock(SystemSettings.class);
        when(settings.promptOptimizeConfig()).thenReturn(
                new SystemSettings.PromptOptimizeConfig(true, "openai", "openai_chat", "https://1.1.1.1/v1", "vision-model", "sk-test"));
        var httpClient = mock(HttpClient.class);
        HttpResponse<String> upstream = mock(HttpResponse.class);
        when(upstream.statusCode()).thenReturn(200);
        when(upstream.body()).thenReturn(
                "{\"choices\":[{\"message\":{\"content\":\"椭圆脸、栗色短发的成年角色，身着深蓝羊毛外套，胸口可见图案刺绣。左膝着地，右脚前撑，侧面平视全身构图。\"}}]}",
                "{\"choices\":[{\"message\":{\"content\":\"保持参考图 2 的服装，并采用参考图 1 的动作。\"}}]}");
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(upstream);

        var service = new PromptOptimizeService(settings, objectMapper, httpClient);
        var input = new PromptOptimizeService.OptimizeRequest("参考图 1 定动作，参考图 2 定服装，参考图 3 定人物",
                "写实人像", "自然重绘", List.of(
                        new PromptOptimizeService.ReferenceInput("pose", "单膝跪", PNG, "侧面"),
                        new PromptOptimizeService.ReferenceInput("costume", "羊毛外套", PNG, "深蓝色"),
                        new PromptOptimizeService.ReferenceInput("portrait", "栗色短发", PNG, null)));

        var result = service.optimize(input);
        assertThat(result.usedVision()).isTrue();
        assertThat(result.optimizedPrompt()).contains("栗色短发", "羊毛外套", "左膝着地").doesNotContain("参考图");
        var request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(request.capture(), any(HttpResponse.BodyHandler.class));
        var payload = readBody(request.getValue());
        assertThat(payload.at("/messages/0/content").asText()).contains("最终生图模型只会收到这段文字", "人像与神态", "服装与配饰", "姿势与构图");
        var parts = payload.at("/messages/1/content");
        assertThat(parts.findValuesAsText("type")).containsExactly("text", "text", "image_url", "text", "image_url", "text", "image_url");
        assertThat(parts.get(0).path("text").asText()).contains("附有图片", "深蓝色", "侧面");

        assertThatThrownBy(() -> service.optimize(input))
                .isInstanceOfSatisfying(ResponseStatusException.class, error -> {
                    assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(error.getReason()).contains("仍引用图片");
                });
    }

    @Test
    @SuppressWarnings("unchecked")
    void returnsCaseTitleAndStandalonePromptFromOneVisionRequest() throws Exception {
        var settings = mock(SystemSettings.class);
        when(settings.promptOptimizeConfig()).thenReturn(
                new SystemSettings.PromptOptimizeConfig(true, "openai", "openai_chat", "https://1.1.1.1/v1", "vision-model", "sk-test"));
        var client = mock(HttpClient.class);
        HttpResponse<String> upstream = mock(HttpResponse.class);
        when(upstream.statusCode()).thenReturn(200);
        String content = "案例标题：晨光里的红裙肖像\r\n\r\n提示词：窗边的红裙人物。\n晨光洒落。";
        when(upstream.body()).thenReturn("{\"choices\":[{\"message\":{\"content\":" + objectMapper.writeValueAsString(content) + "}}]}");
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(upstream);
        var service = new PromptOptimizeService(settings, objectMapper, client);
        var result = service.optimize(new PromptOptimizeService.OptimizeRequest("窗边", "摄影", "自然",
                List.of(new PromptOptimizeService.ReferenceInput("portrait", "人物", PNG, null)), true));
        verify(client).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        assertThat(result.usedVision()).isTrue();
        assertThat(result.caseTitle()).isEqualTo("晨光里的红裙肖像");
        assertThat(result.optimizedPrompt()).isEqualTo("窗边的红裙人物。\n晨光洒落。");
    }

    @Test
    void missingOrInvalidTitleNeverReplacesPromptBody() {
        assertThat(PromptOptimizationFormat.instructions(false)).doesNotContain("案例标题");
        for (String prefix : List.of("", "案例标题：\n", "标题: 参考图 1\n", "案例标题：" + "长".repeat(181) + "\n")) {
            var result = PromptOptimizationFormat.parse(prefix + "第一段\n第二段", true, "openai", "test", false);
            assertThat(result.caseTitle()).isNull();
            assertThat(result.optimizedPrompt()).isEqualTo("第一段\n第二段");
        }
        assertThatThrownBy(() -> PromptOptimizationFormat.parse("案例标题：仅有标题", true, "openai", "test", false))
                .isInstanceOf(ResponseStatusException.class);
    }

    private JsonNode readBody(HttpRequest request) throws Exception {
        var reader = HttpResponse.BodySubscribers.ofString(StandardCharsets.UTF_8);
        request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>() {
            public void onSubscribe(Flow.Subscription subscription) { reader.onSubscribe(subscription); }
            public void onNext(ByteBuffer bytes) { reader.onNext(List.of(bytes)); }
            public void onError(Throwable error) { reader.onError(error); }
            public void onComplete() { reader.onComplete(); }
        });
        return objectMapper.readTree(reader.getBody().toCompletableFuture().get());
    }

    @Test
    void parsesEnvironmentProxyUrls() {
        var httpProxy = StudioNetwork.parseEnvProxy("http://127.0.0.1:9527");
        assertThat(httpProxy).isNotNull();
        assertThat(httpProxy.type()).isEqualTo(java.net.Proxy.Type.HTTP);
        assertThat(httpProxy.address().toString()).contains("9527");

        var socksProxy = StudioNetwork.parseEnvProxy("socks5://127.0.0.1:10808");
        assertThat(socksProxy).isNotNull();
        assertThat(socksProxy.type()).isEqualTo(java.net.Proxy.Type.SOCKS);
    }
}
