package com.mayday.frameset.media;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * 封装上传图片的校验结果与元信息（尺寸、SHA-256 哈希、归一化扩展名与 MIME 类型）。
 */
public record UploadedImage(MultipartFile file, int width, int height, String sha256, String extension, String type) {
    public String filename() {
        return sha256 + "." + extension;
    }

    /**
     * 解析并校验上传图片的真实文件头（仅允许 JPG/PNG 且与后缀一致）、分辨率上限（2400 万像素），
     * 并通过降采样解码验证图片体未损坏，最后计算 SHA-256 哈希。
     */
    public static UploadedImage inspect(MultipartFile file, String name) throws IOException {
        if (name == null || !name.matches("(?i).+\\.(?:jpe?g|png)") || file.isEmpty()) {
            throw invalid("请选择有效的 JPG 或 PNG 图片");
        }
        byte[] bytes = file.getBytes();
        try (var image = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(image);
            if (!readers.hasNext()) throw invalid("无法读取图片：" + name);
            var reader = readers.next();
            try {
                reader.setInput(image, true, true);
                boolean jpeg = reader.getFormatName().equalsIgnoreCase("JPEG");
                boolean png = reader.getFormatName().equalsIgnoreCase("PNG");
                if ((!jpeg && !png) || jpeg != name.toLowerCase(java.util.Locale.ROOT).matches(".*\\.jpe?g")) {
                    throw invalid("图片格式与文件名不匹配：" + name);
                }
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > 8192 || height > 8192 || (long) width * height > 24000000) {
                    throw invalid("图片像素尺寸过大：" + name);
                }
                var parameters = reader.getDefaultReadParam();
                int sample = Math.max(1, Math.max(width, height) / 900);
                parameters.setSourceSubsampling(sample, sample, 0, 0);
                reader.read(0, parameters);
                String hash = HexFormat.of().formatHex(digest().digest(bytes));
                return new UploadedImage(file, width, height, hash, jpeg ? "jpg" : "png", jpeg ? "image/jpeg" : "image/png");
            } finally {
                reader.dispose();
            }
        }
    }

    public static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
