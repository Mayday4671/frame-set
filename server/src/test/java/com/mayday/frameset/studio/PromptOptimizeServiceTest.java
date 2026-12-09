package com.mayday.frameset.studio;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.setting.SystemSettings;
import org.junit.jupiter.api.Test;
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
        assertThat(PromptOptimizeService.isBlockedAddress(InetAddress.getByName("127.0.0.1"))).isTrue();
        assertThat(PromptOptimizeService.isBlockedAddress(InetAddress.getByName("10.0.0.8"))).isTrue();
        assertThat(PromptOptimizeService.isBlockedAddress(InetAddress.getByName("192.168.1.5"))).isTrue();
        assertThat(PromptOptimizeService.isBlockedAddress(InetAddress.getByName("100.64.0.1"))).isTrue();
        assertThat(PromptOptimizeService.isBlockedAddress(InetAddress.getByName("1.1.1.1"))).isFalse();

        assertThatThrownBy(() -> PromptOptimizeService.validatePublicHttpsUri(URI.create("https://localhost/v1")))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> PromptOptimizeService.validatePublicHttpsUri(URI.create("http://api.openai.com/v1")))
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

        assertThat(PromptOptimizeService.resolveAndValidateEndpoint("custom", "openai_responses", "https://1.1.1.1/v1", "gpt-5").toString())
                .isEqualTo("https://1.1.1.1/v1/responses");
        assertThat(PromptOptimizeService.resolveAndValidateEndpoint("custom", "anthropic_messages", "https://1.1.1.1/v1", "claude-sonnet-4-5").toString())
                .isEqualTo("https://1.1.1.1/v1/messages");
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
        when(goodText.body()).thenReturn("{\"choices\":[{\"message\":{\"content\":\"纯文本降级优化结果\"}}]}");

        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(badVision)
                .thenReturn(goodText);

        var service = new PromptOptimizeService(settings, objectMapper, httpClient);
        var tinyPng = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+ip1sAAAAASUVORK5CYII=";
        var result = service.optimize(new PromptOptimizeService.OptimizeRequest(
                "原始草稿", "写实人像", "自然重绘",
                List.of(new PromptOptimizeService.ReferenceInput("pose", "单膝跪", tinyPng))
        ));

        verify(httpClient, times(2)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        assertThat(result.usedVision()).isFalse();
        assertThat(result.optimizedPrompt()).isEqualTo("纯文本降级优化结果");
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
        var tinyPng = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+ip1sAAAAASUVORK5CYII=";
        var result = service.optimize(new PromptOptimizeService.OptimizeRequest(
                "原始草稿", "写实人像", "自然重绘",
                List.of(new PromptOptimizeService.ReferenceInput("pose", "单膝跪", tinyPng))
        ));

        verify(httpClient, times(2)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        assertThat(result.usedVision()).isFalse();
        assertThat(result.optimizedPrompt()).isEqualTo("视觉空响应后降级文本优化结果");
    }

    @Test
    void parsesEnvironmentProxyUrls() {
        var httpProxy = PromptOptimizeService.parseEnvProxy("http://127.0.0.1:9527");
        assertThat(httpProxy).isNotNull();
        assertThat(httpProxy.type()).isEqualTo(java.net.Proxy.Type.HTTP);
        assertThat(httpProxy.address().toString()).contains("9527");

        var socksProxy = PromptOptimizeService.parseEnvProxy("socks5://127.0.0.1:10808");
        assertThat(socksProxy).isNotNull();
        assertThat(socksProxy.type()).isEqualTo(java.net.Proxy.Type.SOCKS);
    }
}
