package com.mayday.frameset.admin;

import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;

final class AdminCsv {
    private final BufferedWriter writer;

    AdminCsv(OutputStream output) throws IOException {
        writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        writer.write('\uFEFF');
    }

    static OutputStream download(HttpServletResponse response, String filename) throws IOException {
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString());
        return response.getOutputStream();
    }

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
