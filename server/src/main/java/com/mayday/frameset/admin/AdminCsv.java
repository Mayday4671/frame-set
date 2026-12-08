package com.mayday.frameset.admin;

import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;

/**
 * 后台 UTF-8 CSV 流式导出写入器。
 * <p>自动写入 UTF-8 BOM 方便 Excel 直接识别中文，并对可能触发电子表格公式注入的前缀字符自动加单引号转义。</p>
 */
final class AdminCsv {
    private final BufferedWriter writer;

    AdminCsv(OutputStream output) throws IOException {
        writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        // 写入 UTF-8 BOM，避免 Windows Excel 打开中文 CSV 时乱码。
        writer.write('\uFEFF');
    }

    /**
     * 设置附件下载响应头并返回底层输出流。
     */
    static OutputStream download(HttpServletResponse response, String filename) throws IOException {
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString());
        return response.getOutputStream();
    }

    /**
     * 写入一行 CSV 记录，自动执行双引号转义与防公式注入处理。
     */
    void row(Object... values) throws IOException {
        for (int index = 0; index < values.length; index++) {
            if (index != 0) writer.write(',');
            Object value = values[index];
            if (value == null) continue;
            if (value instanceof Number) {
                writer.write(value.toString());
                continue;
            }
            String text = value.toString();
            String trimmed = text.stripLeading();
            writer.write('"');
            // 防止 Excel/Calc 将以 = + - @ 或控制空白开头的文本解释为可执行公式（CSV Injection）。
            if (text.startsWith("\t") || text.startsWith("\r") || text.startsWith("\n")
                    || (!trimmed.isEmpty() && "=+-@＝＋－＠".indexOf(trimmed.charAt(0)) >= 0)) writer.write('\'');
            writer.write(text.replace("\"", "\"\""));
            writer.write('"');
        }
        writer.write("\r\n");
    }

    void flush() throws IOException {
        writer.flush();
    }
}
