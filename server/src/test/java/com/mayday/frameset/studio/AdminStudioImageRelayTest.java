package com.mayday.frameset.studio;

import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.setting.StudioImageSettings;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.http.message.BasicClassicHttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminStudioImageRelayTest {
    @Test
    @SuppressWarnings("unchecked")
    void addsStoredKeyOnServerAndRejectsAResponseEchoingIt() throws Exception {
        String key = "fixture-studio-secret";
        String endpoint = "https://api.openai.com/v1";
        String body = "fixture multipart body";
        var settings = mock(StudioImageSettings.class);
        when(settings.get("openai")).thenReturn(new StudioImageSettings.Credential("openai", endpoint, "example-model", key));
        var mapper = new ObjectMapper();
        var factory = mapper.getFactory();
        factory.setStreamReadConstraints(factory.streamReadConstraints().rebuild().maxStringLength(1000).build());
        var relay = new AdminStudioImageRelay(mapper, settings);
        assertEquals(1000, factory.streamReadConstraints().getMaxStringLength());
        var client = mock(CloseableHttpClient.class);
        ((CloseableHttpClient) ReflectionTestUtils.getField(relay, "officialClient")).close();
        ReflectionTestUtils.setField(relay, "officialClient", client);
        try {
            var base64 = "AAAA".repeat(5000);
            var responseBody = new String[] {"{\"data\":[{\"b64_json\":\"" + base64 + "\"}]}"};
            when(client.execute(any(ClassicHttpRequest.class), any(HttpClientResponseHandler.class))).thenAnswer(invocation -> {
                ClassicHttpRequest outgoing = invocation.getArgument(0);
                assertEquals(endpoint + "/images/edits", outgoing.getUri().toString());
                assertEquals("Bearer " + key, outgoing.getFirstHeader("Authorization").getValue());
                assertEquals("multipart/form-data; boundary=fixture", outgoing.getEntity().getContentType());
                assertEquals(body, new String(outgoing.getEntity().getContent().readAllBytes(), StandardCharsets.UTF_8));
                var response = new BasicClassicHttpResponse(200);
                response.setEntity(new StringEntity(responseBody[0], ContentType.APPLICATION_JSON));
                HttpClientResponseHandler<JsonNode> handler = invocation.getArgument(1);
                return handler.handleResponse(response);
            });
            var incoming = new MockHttpServletRequest();
            incoming.setContent(body.getBytes(StandardCharsets.UTF_8));
            var payload = relay.relay("openai", endpoint + "/images/edits", "POST", "multipart/form-data; boundary=fixture", incoming);
            assertEquals(base64, payload.path("data").path(0).path("b64_json").asText());

            responseBody[0] = "<html>Bad Gateway</html>";
            var malformed = new MockHttpServletRequest();
            malformed.setContent(body.getBytes(StandardCharsets.UTF_8));
            var invalid = assertThrows(ResponseStatusException.class,
                    () -> relay.relay("openai", endpoint + "/images/edits", "POST", "multipart/form-data; boundary=fixture", malformed));
            assertEquals("生图服务返回的数据格式异常。", invalid.getReason());

            responseBody[0] = "{\"debug\":\"" + key + "\"}";
            var replay = new MockHttpServletRequest();
            replay.setContent(body.getBytes(StandardCharsets.UTF_8));
            var error = assertThrows(ResponseStatusException.class,
                    () -> relay.relay("openai", endpoint + "/images/edits", "POST", "multipart/form-data; boundary=fixture", replay));
            assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
        } finally {
            relay.close();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "'{\"error\":{\"message\":\"Your request was rejected by the safety system.\"}}', 'Your request was rejected by the safety system.'",
            "'{\"message\":\"Unsupported image size: 1080x2400.\"}', 'Unsupported image size: 1080x2400.'",
            "'{\"error\":{\"message\":\"Invalid key fixture+studio+secret or fixture%2Bstudio%2Bsecret.\"}}', 'Invalid key [已隐藏] or [已隐藏].'",
            "'{\"error\":{\"message\":\"Invalid API key: sk-prefix****suffix\"}}', 'Invalid API key: [已隐藏]'",
            "'<html>fixture+studio+secret</html>', '生图服务商拒绝了请求，请检查全局配置与服务商状态。'"
    })
    @SuppressWarnings("unchecked")
    void reportsProviderErrorWithoutExposingCredentials(String responseBody, String expectedDetail) throws Exception {
        String endpoint = "https://api.openai.com/v1";
        var settings = mock(StudioImageSettings.class);
        when(settings.get("openai")).thenReturn(
                new StudioImageSettings.Credential("openai", endpoint, "example-model", "fixture+studio+secret"));
        var relay = new AdminStudioImageRelay(new ObjectMapper(), settings);
        var client = mock(CloseableHttpClient.class);
        ((CloseableHttpClient) ReflectionTestUtils.getField(relay, "officialClient")).close();
        ReflectionTestUtils.setField(relay, "officialClient", client);
        try {
            when(client.execute(any(ClassicHttpRequest.class), any(HttpClientResponseHandler.class))).thenAnswer(invocation -> {
                var response = new BasicClassicHttpResponse(400);
                response.setEntity(new StringEntity(responseBody, ContentType.APPLICATION_JSON));
                HttpClientResponseHandler<JsonNode> handler = invocation.getArgument(1);
                return handler.handleResponse(response);
            });
            var incoming = new MockHttpServletRequest();
            incoming.setContent("{}".getBytes(StandardCharsets.UTF_8));
            var error = assertThrows(ResponseStatusException.class,
                    () -> relay.relay("openai", endpoint + "/images/generations", "POST", "application/json", incoming));
            assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
            assertEquals(expectedDetail, error.getBody().getDetail());
        } finally {
            relay.close();
        }
    }

    @Test
    void bindsEachRequestToTheSavedEndpointAndOperation() {
        String endpoint = "https://example.com/service/v1";
        assertEquals(endpoint + "/images/edits",
                AdminStudioImageRelay.permittedTarget("openai", endpoint, endpoint + "/images/edits", "POST").toString());
        assertThrows(ResponseStatusException.class, () -> AdminStudioImageRelay.permittedTarget(
                "openai", endpoint, "https://another.example/images/edits", "POST"));
        assertThrows(ResponseStatusException.class, () -> AdminStudioImageRelay.permittedTarget(
                "openai", endpoint, endpoint + "/account", "GET"));
    }
}
