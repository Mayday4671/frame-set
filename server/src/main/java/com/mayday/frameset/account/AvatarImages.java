package com.mayday.frameset.account;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * 用户头像上传校验与重编码工具。
 * <p>仅接受 5 MB 且宽高不超过 4096px 的真实 PNG/JPEG 图片，通过中心正方形裁剪并重新编码为
 * 384×384 白底 JPEG，剥离原始 EXIF 元数据及潜在恶意载荷。</p>
 */
final class AvatarImages {
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final int MAX_DIMENSION = 4096;
    private static final int AVATAR_SIZE = 384;

    private AvatarImages() {}

    /**
     * 校验上传的头像文件并转为标准化正方形 JPEG 字节数组。
     */
    static byte[] encode(MultipartFile file) {
        if (file.isEmpty() || file.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择 5 MB 以内的头像图片");
        }

        try (var raw = file.getInputStream(); var image = new MemoryCacheImageInputStream(raw)) {
            var readers = ImageIO.getImageReaders(image);
            if (!readers.hasNext()) throw invalidImage();

            var reader = readers.next();
            try {
                if (!"png".equalsIgnoreCase(reader.getFormatName()) && !"jpeg".equalsIgnoreCase(reader.getFormatName())) {
                    throw invalidImage();
                }
                reader.setInput(image, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "头像宽高需在 1 至 4096 像素之间");
                }
                // 按目标 384px 头像尺寸的 2 倍做读取期降采样，防止 4096×4096 高压缩 PNG 解码瞬间占用 64MB 堆内存。
                int sample = Math.max(1, Math.min(width, height) / (AVATAR_SIZE * 2));
                var param = reader.getDefaultReadParam();
                if (sample > 1) {
                    param.setSourceSubsampling(sample, sample, 0, 0);
                }
                return squareJpeg(reader.read(0, param));
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException ex) {
            throw invalidImage();
        }
    }

    /**
     * 将源图按短边居中裁切为正方形并缩放到不超过 384px，透明通道以纯白底填充后输出 JPEG。
     */
    private static byte[] squareJpeg(BufferedImage source) throws IOException {
        int side = Math.min(source.getWidth(), source.getHeight());
        int size = Math.min(AVATAR_SIZE, side);
        int left = (source.getWidth() - side) / 2;
        int top = (source.getHeight() - side) / 2;
        var output = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        var graphics = output.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, size, size);
            graphics.drawImage(source, 0, 0, size, size, left, top, left + side, top + side, null);
        } finally {
            graphics.dispose();
        }
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(output, "jpeg", bytes);
        return bytes.toByteArray();
    }

    private static ResponseStatusException invalidImage() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择有效的 JPG 或 PNG 图片");
    }
}
