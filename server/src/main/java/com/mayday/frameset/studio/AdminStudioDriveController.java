package com.mayday.frameset.studio;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Principal;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;

import com.mayday.frameset.setting.StudioDriveSettings;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

/**
 * 管理后台 Google 云盘同步接口，负责 OAuth 授权发起与回调、目标文件夹绑定、断开连接与失败任务重试。
 */
@RestController
@RequestMapping(AdminStudioDriveController.BASE)
class AdminStudioDriveController {
    static final String BASE = "/api/admin/settings/studio-drive";
    private static final String SETUP_COOKIE = "FRAMESET_STUDIO_DRIVE_SETUP";
    private static final String SETTINGS = "/admin/settings?group=studio-drive";
    private final SecureRandom random = new SecureRandom();
    private final GoogleDriveClient drive;
    private final StudioDriveSettings settings;
    private final StudioDriveSync sync;
    private final StudioDriveAuthorization authorization;

    AdminStudioDriveController(GoogleDriveClient drive, StudioDriveSettings settings, StudioDriveSync sync,
                               StudioDriveAuthorization authorization) {
        this.drive = drive;
        this.settings = settings;
        this.sync = sync;
        this.authorization = authorization;
    }

    /** 查询云盘连接状态和近期上传任务。 */
    @GetMapping
    Status status(@CookieValue(name = SETUP_COOKIE, required = false) String setup, Principal admin) {
        var grant = authorization.grant(validSetup(setup), admin.getName());
        var connection = settings.connection();
        return new Status(drive.configured(), grant != null, connection == null ? null : connection.folderId(),
                connection == null ? null : connection.folderName(), sync.recent());
    }

    /** 为当前管理员发起云盘授权。 */
    @PostMapping("/authorize")
    ResponseEntity<Authorize> authorize(@CookieValue(name = SETUP_COOKIE, required = false) String previous, Principal admin) {
        String state = randomToken();
        String verifier = randomToken();
        String url = drive.authorizationUrl(state, challenge(verifier));
        authorization.start(state, admin.getName(), verifier);
        authorization.clear(validSetup(previous), admin.getName());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, setupCookie(state)).body(new Authorize(url));
    }

    /** 校验授权回调并交换临时凭据。 */
    @GetMapping("/callback")
    ResponseEntity<Void> callback(@RequestParam(defaultValue = "") String state, @RequestParam(defaultValue = "") String code,
                                  @CookieValue(name = SETUP_COOKIE, required = false) String cookie, Principal admin) {
        String setup = validSetup(cookie);
        if (setup == null || !setup.equals(state)) return back("expired", null);
        String verifier = authorization.consumeVerifier(setup, admin.getName());
        if (verifier == null) return back("expired", null);
        if (code.isEmpty() || code.length() > 2048) return back("cancelled", setupCookie(""));
        try {
            var token = drive.exchange(code, verifier);
            if (token.refreshToken() == null || token.refreshToken().isBlank()) return back("error", setupCookie(""));
            authorization.grant(setup, admin.getName(), token);
            return back("pick", setupCookie(setup));
        } catch (RestClientException | ResponseStatusException ignored) {
            return back("error", setupCookie(""));
        }
    }

    /** 获取选择云盘目录所需的短期配置。 */
    @PostMapping("/picker")
    ResponseEntity<GoogleDriveClient.Picker> picker(@CookieValue(name = SETUP_COOKIE, required = false) String cookie, Principal admin) {
        String previous = validSetup(cookie);
        var grant = authorization.grant(previous, admin.getName());
        var response = ResponseEntity.ok().cacheControl(CacheControl.noStore());
        if (grant == null) {
            var connection = settings.connection();
            if (!drive.configured() || connection == null) throw authorizationRequired();
            String accessToken;
            try {
                accessToken = drive.refresh(connection.refreshToken());
            } catch (RestClientException ignored) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Google 云盘授权暂不可用，请重新授权后选择文件夹。");
            }
            String setup = randomToken();
            grant = new GoogleDriveClient.Token(accessToken, connection.refreshToken());
            authorization.grant(setup, admin.getName(), grant);
            authorization.clear(previous, admin.getName());
            response.header(HttpHeaders.SET_COOKIE, setupCookie(setup));
        }
        return response.body(drive.picker(grant.accessToken()));
    }

    /** 核验所选目录并保存同步目标。 */
    @PostMapping("/connect")
    ResponseEntity<Void> connect(@RequestBody @Valid Selection input,
                                 @CookieValue(name = SETUP_COOKIE, required = false) String cookie, Principal admin) {
        String setup = validSetup(cookie);
        var grant = requireGrant(setup, admin);
        try {
            var folder = drive.checkFolder(input.folderId(), grant.accessToken());
            settings.connect(new StudioDriveSettings.Connection(folder.id(), grant.refreshToken(), folder.name()), admin.getName());
            authorization.clear(setup, admin.getName());
            return clearCookie();
        } catch (RestClientException ignored) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Google 云盘无法访问该文件夹，请重新授权后选择可写入的目标文件夹。");
        }
    }

    /** 解除当前云盘连接。 */
    @DeleteMapping
    ResponseEntity<Void> disconnect(@CookieValue(name = SETUP_COOKIE, required = false) String setup, Principal admin) {
        authorization.clear(validSetup(setup), admin.getName());
        settings.disconnect();
        return clearCookie();
    }

    /** 重新安排指定的失败任务。 */
    @PostMapping("/uploads/{id}/retry")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void retry(@PathVariable long id) { sync.retry(id); }

    private GoogleDriveClient.Token requireGrant(String setup, Principal admin) {
        var grant = authorization.grant(setup, admin.getName());
        if (grant == null) throw authorizationRequired();
        return grant;
    }

    private static ResponseStatusException authorizationRequired() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "授权已过期，请重新连接 Google 云盘。");
    }

    private static String validSetup(String setup) {
        return setup != null && setup.matches("[A-Za-z0-9_-]{43}") ? setup : null;
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String challenge(String verifier) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private String setupCookie(String setup) {
        return ResponseCookie.from(SETUP_COOKIE, setup).httpOnly(true).secure(drive.secureCallback())
                .sameSite("Lax").path(BASE).maxAge(setup.isEmpty() ? 0 : StudioDriveAuthorization.LIFETIME_SECONDS)
                .build().toString();
    }

    private ResponseEntity<Void> clearCookie() {
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, setupCookie("")).build();
    }

    private static ResponseEntity<Void> back(String result, String cookie) {
        var redirect = ResponseEntity.status(HttpStatus.SEE_OTHER).location(URI.create(SETTINGS + "&drive=" + result))
                .cacheControl(CacheControl.noStore()).header("Referrer-Policy", "no-referrer");
        if (cookie != null) redirect.header(HttpHeaders.SET_COOKIE, cookie);
        return redirect.build();
    }

    /** 云盘配置状态、目录和近期上传记录。 */
    record Status(boolean configured, boolean choosingFolder, String folderId, String folderName,
                  List<StudioDriveSync.UploadView> uploads) {}
    /** 供浏览器跳转的授权地址。 */
    record Authorize(String url) {}
    /** 管理员选定的目标文件夹标识。 */
    record Selection(@NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,128}") String folderId) {}
}
