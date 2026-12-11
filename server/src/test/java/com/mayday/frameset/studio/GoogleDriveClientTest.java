package com.mayday.frameset.studio;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoogleDriveClientTest {
    private static final String UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&supportsAllDrives=true&fields=id";
    private static final String FILE_URL = "https://www.googleapis.com/drive/v3/files/file-1?supportsAllDrives=true&fields=id,name,mimeType,parents,trashed,capabilities(canAddChildren)";
    private final GoogleDriveClient drive = new GoogleDriveClient("123-project.apps.googleusercontent.com", "fixture-secret",
            "http://127.0.0.1:3100/api/admin/settings/studio-drive/callback", "fixture-picker");
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer google = MockRestServiceServer.bindTo(builder).build();
    private final ByteArrayResource image = new ByteArrayResource("fixture image".getBytes(StandardCharsets.UTF_8));

    GoogleDriveClientTest() {
        ReflectionTestUtils.setField(drive, "http", builder.build());
    }

    @Test
    void uploadsImageAndMetadataAsRelatedParts() {
        google.expect(requestTo(UPLOAD_URL)).andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer fixture-token"))
                .andExpect(header("Content-Type", startsWith("multipart/related")))
                .andExpect(content().string(containsString("\"parents\":[\"folder-1\"]")))
                .andExpect(content().string(containsString("\"id\":\"file-1\"")))
                .andExpect(content().string(containsString("fixture image")))
                .andRespond(withSuccess("{\"id\":\"file-1\"}", MediaType.APPLICATION_JSON));

        drive.upload("file-1", "folder-1", "wallpaper.png", image, MediaType.IMAGE_PNG, "fixture-token");
        google.verify();
    }

    @Test
    void acceptsRetryConflictOnlyWhenTheFileIsInTheIntendedFolder() {
        google.expect(requestTo(UPLOAD_URL)).andRespond(withStatus(HttpStatus.CONFLICT));
        google.expect(requestTo(FILE_URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"id\":\"file-1\",\"parents\":[\"folder-1\"]}", MediaType.APPLICATION_JSON));
        google.expect(requestTo(UPLOAD_URL)).andRespond(withStatus(HttpStatus.CONFLICT));
        google.expect(requestTo(FILE_URL)).andRespond(withSuccess("{\"id\":\"file-1\",\"parents\":[\"different\"]}", MediaType.APPLICATION_JSON));

        drive.upload("file-1", "folder-1", "wallpaper.png", image, MediaType.IMAGE_PNG, "fixture-token");
        assertThrows(RestClientResponseException.class,
                () -> drive.upload("file-1", "folder-1", "wallpaper.png", image, MediaType.IMAGE_PNG, "fixture-token"));
        google.verify();
    }

    @Test
    void acceptsNewFolderNamesOnlyWhenGoogleConfirmsWriteAccess() {
        String url = FILE_URL.replace("file-1", "selected-folder");
        String metadata = "{\"id\":\"selected-folder\",\"name\":\"新壁纸目录\",\"mimeType\":\"application/vnd.google-apps.folder\","
                + "\"capabilities\":{\"canAddChildren\":%s}}";
        google.expect(requestTo(url)).andRespond(withSuccess(metadata.formatted(true), MediaType.APPLICATION_JSON));
        google.expect(requestTo(url)).andRespond(withSuccess(metadata.formatted(false), MediaType.APPLICATION_JSON));

        assertEquals("新壁纸目录", drive.checkFolder("selected-folder", "fixture-token").name());
        assertThrows(ResponseStatusException.class, () -> drive.checkFolder("selected-folder", "fixture-token"));
        google.verify();
    }
}
