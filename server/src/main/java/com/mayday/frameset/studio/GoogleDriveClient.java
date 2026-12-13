package com.mayday.frameset.studio;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Google Drive 与 OAuth 2.0 HTTP 客户端，负责授权链接构造、令牌交换与刷新、文件夹校验及多部分文件上传。
 */
@Component
class GoogleDriveClient {
    private static final String CALLBACK = "/api/admin/settings/studio-drive/callback";
    private static final String SCOPE = "https://www.googleapis.com/auth/drive.file";
    private static final String FILES = "https://www.googleapis.com/drive/v3/files";
    private final RestClient http;
    private final String clientId;
    private final String clientSecret;
    private final String redirect;
    private final String pickerKey;

    GoogleDriveClient(@Value("${FRAMESET_GOOGLE_CLIENT_ID:}") String clientId,
                      @Value("${FRAMESET_GOOGLE_CLIENT_SECRET:}") String clientSecret,
                      @Value("${FRAMESET_STUDIO_DRIVE_REDIRECT_URI:}") String redirect,
                      @Value("${FRAMESET_STUDIO_DRIVE_PICKER_API_KEY:}") String pickerKey) {
        this.clientId = clientId.strip();
        this.clientSecret = clientSecret.strip();
        this.redirect = redirect.strip();
        this.pickerKey = pickerKey.strip();
        var requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(25));
        this.http = RestClient.builder().requestFactory(requestFactory).build();
    }

    /** 判断云盘授权所需参数是否齐全。 */
    boolean configured() {
        if (!clientId.matches("[0-9]+-[a-zA-Z0-9_-]+\\.apps\\.googleusercontent\\.com")
                || clientSecret.isEmpty() || pickerKey.isEmpty()) return false;
        try {
            URI uri = URI.create(redirect);
            return uri.getHost() != null && uri.getUserInfo() == null && uri.getQuery() == null && uri.getFragment() == null
                    && CALLBACK.equals(uri.getPath()) && ("https".equals(uri.getScheme())
                    || "http".equals(uri.getScheme()) && List.of("localhost", "127.0.0.1", "[::1]").contains(uri.getHost()));
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    /** 检查授权回调地址的安全条件。 */
    boolean secureCallback() { return redirect.startsWith("https://"); }

    /** 生成包含状态参数的授权链接。 */
    String authorizationUrl(String state, String challenge) {
        if (!configured()) throw new ResponseStatusException(HttpStatus.CONFLICT, "请先配置 Google 云盘 OAuth 客户端和 Picker API Key。");
        return UriComponentsBuilder.fromUriString("https://accounts.google.com/o/oauth2/v2/auth")
                .queryParam("client_id", clientId).queryParam("redirect_uri", redirect)
                .queryParam("response_type", "code").queryParam("scope", SCOPE)
                .queryParam("access_type", "offline").queryParam("prompt", "consent")
                .queryParam("state", state).queryParam("code_challenge", challenge)
                .queryParam("code_challenge_method", "S256").build().encode().toUriString();
    }

    /** 用授权码交换云盘访问凭据。 */
    Token exchange(String code, String verifier) {
        return token(Map.of("grant_type", "authorization_code", "code", code, "code_verifier", verifier, "redirect_uri", redirect));
    }

    /** 使用刷新令牌获取新的访问令牌。 */
    String refresh(String refreshToken) {
        return token(Map.of("grant_type", "refresh_token", "refresh_token", refreshToken)).accessToken();
    }

    private Token token(Map<String, String> parameters) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        parameters.forEach(form::add);
        Token token = http.post().uri("https://oauth2.googleapis.com/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(Token.class);
        if (token == null || token.accessToken() == null || token.accessToken().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Google 云盘授权响应不完整。");
        }
        return token;
    }

    /** 提供目录选择器所需的短期访问参数。 */
    Picker picker(String accessToken) {
        return new Picker(accessToken, pickerKey, clientId.substring(0, clientId.indexOf('-')));
    }

    /** 检查目标是否为可写入的云盘目录。 */
    DriveFile checkFolder(String selectedId, String token) {
        DriveFile folder = file(selectedId, token);
        if (!selectedId.equals(folder.id()) || folder.name() == null || folder.name().isBlank()
                || !"application/vnd.google-apps.folder".equals(folder.mimeType())
                || folder.capabilities() == null || !folder.capabilities().canAddChildren() || folder.trashed()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择可写入的 Google 云盘文件夹。");
        }
        return folder;
    }

    /** 预先申请文件标识以支持上传重试。 */
    String newFileId(String token) {
        var ids = http.get().uri(FILES + "/generateIds?count=1&space=drive&type=files")
                .headers(headers -> headers.setBearerAuth(token)).retrieve().body(FileIds.class);
        if (ids == null || ids.ids() == null || ids.ids().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Google 云盘未返回文件编号。");
        }
        return ids.ids().getFirst();
    }

    /** 使用指定文件标识上传图片。 */
    void upload(String id, String folder, String name, Resource resource, MediaType type, String token) {
        var parts = new LinkedMultiValueMap<String, Object>();
        var metadataHeaders = new HttpHeaders();
        metadataHeaders.setContentType(MediaType.APPLICATION_JSON);
        parts.add("metadata", new HttpEntity<>(Map.of("id", id, "name", name, "parents", List.of(folder)), metadataHeaders));
        var mediaHeaders = new HttpHeaders();
        mediaHeaders.setContentType(type);
        parts.add("media", new HttpEntity<>(resource, mediaHeaders));
        try {
            var saved = http.post().uri("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&supportsAllDrives=true&fields=id")
                    .headers(headers -> headers.setBearerAuth(token)).contentType(MediaType.MULTIPART_RELATED)
                    .body(parts).retrieve().body(DriveFile.class);
            if (saved == null || !id.equals(saved.id())) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Google 云盘未确认图片上传。");
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() != 409) throw ex;
            var saved = file(id, token);
            if (saved.trashed() || saved.parents() == null || !saved.parents().contains(folder)) throw ex;
        }
    }

    private DriveFile file(String id, String token) {
        return Objects.requireNonNull(http.get().uri(FILES + "/{id}?supportsAllDrives=true&fields=id,name,mimeType,parents,trashed,capabilities(canAddChildren)", id)
                .headers(headers -> headers.setBearerAuth(token)).retrieve().body(DriveFile.class));
    }

    /** 云盘接口签发的访问与刷新凭据。 */
    record Token(@JsonProperty("access_token") String accessToken, @JsonProperty("refresh_token") String refreshToken) {}
    /** 供目录选择器使用的授权参数。 */
    record Picker(String accessToken, String apiKey, String projectNumber) {}
    /** 核验文件或文件夹所需的元数据。 */
    record DriveFile(String id, String name, String mimeType, List<String> parents, boolean trashed, Capabilities capabilities) {}
    /** 云盘文件的操作权限。 */
    record Capabilities(boolean canAddChildren) {}
    /** 云盘预分配的文件标识列表。 */
    record FileIds(List<String> ids) {}
}
