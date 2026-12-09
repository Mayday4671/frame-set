package com.mayday.frameset.media;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 本地媒体存储组件单元测试：验证原子落盘去重、回滚清理、空值防御及外链 HTTPS 重定向校验。
 */
class MediaStorageTest {

    @TempDir
    Path tempDir;

    @Test
    void saveImportDeduplicatesAndSupportsRollbackDeletion() throws Exception {
        var storage = new MediaStorage(tempDir, new MockEnvironment());
        String key = "imports/" + "a".repeat(64) + ".png";

        assertThat(storage.saveImport(key, new ByteArrayInputStream(new byte[]{1, 2, 3}))).isTrue();
        assertThat(storage.saveImport(key, new ByteArrayInputStream(new byte[]{1, 2, 3}))).isFalse();
        assertThat(Files.exists(tempDir.resolve(key))).isTrue();

        storage.deleteImportQuietly(key);
        assertThat(Files.exists(tempDir.resolve(key))).isFalse();
    }

    @Test
    void rejectsNullKeyOrUnsafeRemoteRedirectWithNotFound() {
        var storage = new MediaStorage(tempDir, new MockEnvironment());

        assertThatThrownBy(() -> storage.serve(null, null, "image/png", false))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        assertThatThrownBy(() -> storage.serve("http://example.com/unsafe.png", null, null, false))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        var okRedirect = storage.serve("https://cdn.example.com/pic.png", null, null, false);
        assertThat(okRedirect.getStatusCode()).isEqualTo(HttpStatus.TEMPORARY_REDIRECT);
    }
}
