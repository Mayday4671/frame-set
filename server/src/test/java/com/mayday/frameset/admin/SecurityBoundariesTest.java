package com.mayday.frameset.admin;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 后台核心安全边界单元测试：覆盖 CSV 防公式注入、远程图防 SSRF 及 X 帖子链接白名单提取。
 */
class SecurityBoundariesTest {

    @Test
    void adminCsvEscapesFormulaInjection() throws Exception {
        var out = new ByteArrayOutputStream();
        var csv = new AdminCsv(out);
        csv.row("=HYPERLINK(\"http://evil\")", " +cmd", "\t-1+1", "普通文本");
        csv.flush();
        String text = out.toString(StandardCharsets.UTF_8);
        assertThat(text).startsWith("\uFEFF");
        assertThat(text).contains("\"'=HYPERLINK(\"\"http://evil\"\")\"");
        assertThat(text).contains("\"' +cmd\"");
        assertThat(text).contains("\"'\t-1+1\"");
        assertThat(text).contains("\"普通文本\"");
    }

    @Test
    void importFilesBlocksUnsafeRemoteImageAddresses() {
        assertThatCode(() -> ImportFiles.validateRemoteAddress("https://pbs.twimg.com/media/abc123.jpg"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> ImportFiles.validateRemoteAddress("http://pbs.twimg.com/media/abc123.jpg"))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> ImportFiles.validateRemoteAddress("https://127.0.0.1/media/a.jpg"))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> ImportFiles.validateRemoteAddress("https://internal.local/a.jpg"))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> ImportFiles.validateRemoteAddress("https://user:pass@example.com/a.jpg"))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void xPostPreviewExtractsOnlyValidStatusIds() {
        assertThat(XPostPreview.postId("https://x.com/openai/status/1234567890123456789")).isEqualTo("1234567890123456789");
        assertThat(XPostPreview.postId("https://twitter.com/i/web/status/987654321")).isEqualTo("987654321");
        assertThatThrownBy(() -> XPostPreview.postId("https://evil.com/openai/status/123456"))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> XPostPreview.postId("https://x.com/openai/status/123456/../../secret"))
                .isInstanceOf(ResponseStatusException.class);
    }
}
