package com.mayday.frameset.studio;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.mayday.frameset.setting.StudioDriveSettings;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminStudioDriveControllerTest {
    private static final String BASE = AdminStudioDriveController.BASE;
    private static final String COOKIE = "FRAMESET_STUDIO_DRIVE_SETUP";
    private static final String STATE = "x".repeat(43);
    private final GoogleDriveClient drive = mock(GoogleDriveClient.class);
    private final StudioDriveAuthorization auth = mock(StudioDriveAuthorization.class);
    private final StudioDriveSettings settings = mock(StudioDriveSettings.class);
    private final org.springframework.test.web.servlet.MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new AdminStudioDriveController(drive, settings, mock(StudioDriveSync.class), auth)).build();

    @Test
    void startsAuthorizationWithAnApiScopedCookie() throws Exception {
        when(drive.authorizationUrl(anyString(), anyString())).thenReturn("https://accounts.google.com/o/oauth2/v2/auth");
        mvc.perform(post(BASE + "/authorize").principal(() -> "ops"))
                .andExpect(status().isOk())
                .andExpect(header().string("Set-Cookie", containsString("Path=" + BASE)))
                .andExpect(header().string("Set-Cookie", containsString("HttpOnly")))
                .andExpect(header().string("Set-Cookie", containsString("SameSite=Lax")));
        verify(auth).start(anyString(), eq("ops"), anyString());
    }

    @Test
    void readsTheCompletedGrantWithoutDependingOnTheSiteSession() throws Exception {
        var token = new GoogleDriveClient.Token("test-access-token", "test-refresh-token");
        when(drive.configured()).thenReturn(true);
        when(auth.consumeVerifier(STATE, "ops")).thenReturn("test-verifier");
        when(drive.exchange("test-code", "test-verifier")).thenReturn(token);
        when(auth.grant(STATE, "ops")).thenReturn(token);
        Cookie cookie = new Cookie(COOKIE, STATE);

        mvc.perform(get(BASE + "/callback").param("state", STATE).param("code", "test-code")
                        .cookie(cookie).principal(() -> "ops"))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/admin/settings?group=studio-drive&drive=pick"));
        verify(auth).grant(STATE, "ops", token);

        mvc.perform(get(BASE).cookie(cookie).principal(() -> "ops"))
                .andExpect(jsonPath("$.choosingFolder").value(true))
                .andExpect(content().string(not(containsString("test-refresh-token"))));
        mvc.perform(get(BASE).principal(() -> "ops")).andExpect(jsonPath("$.choosingFolder").value(false));
        mvc.perform(get(BASE).cookie(cookie).principal(() -> "someone-else")).andExpect(jsonPath("$.choosingFolder").value(false));
    }

    @Test
    void rejectsACallbackThatDoesNotMatchTheBrowserCookie() throws Exception {
        mvc.perform(get(BASE + "/callback").param("state", STATE).param("code", "test-code")
                        .cookie(new Cookie(COOKIE, "y".repeat(43))).principal(() -> "ops"))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/admin/settings?group=studio-drive&drive=expired"));
        verify(drive, never()).exchange(anyString(), anyString());
    }

    @Test
    void opensTheFolderPickerForAnExistingConnectionWithoutRestartingOAuth() throws Exception {
        when(drive.configured()).thenReturn(true);
        when(settings.connection()).thenReturn(new StudioDriveSettings.Connection("previous-folder", "test-refresh-token", "初始壁纸库"));
        when(drive.refresh("test-refresh-token")).thenReturn("new-access-token");
        when(drive.picker("new-access-token")).thenReturn(new GoogleDriveClient.Picker("new-access-token", "picker-key", "123"));

        mvc.perform(post(BASE + "/picker").principal(() -> "ops"))
                .andExpect(status().isOk())
                .andExpect(header().string("Set-Cookie", containsString(COOKIE + "=")))
                .andExpect(jsonPath("$.accessToken").value("new-access-token"))
                .andExpect(content().string(not(containsString("test-refresh-token"))));
        verify(auth).grant(anyString(), eq("ops"), eq(new GoogleDriveClient.Token("new-access-token", "test-refresh-token")));
    }
}
