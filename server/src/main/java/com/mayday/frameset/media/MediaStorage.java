package com.mayday.frameset.media;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

/**
 * 本地媒体文件存取与分发组件。
 * <p>负责导入图片的去重原子落盘、路径穿越校验、安全响应头加固以及外链图片的 307 无 Referrer 重定向。</p>
 */
@Component
public class MediaStorage {

    /** 允许对外提供的安全位图 MIME 白名单（非演示模式禁止 SVG，防止脚本注入） */
    private static final Set<String> IMAGE_TYPES = Set.of(
            "image/jpeg", "image/png", "image/webp", "image/avif", "image/gif");
    private final Path root;
    private final boolean demoEnabled;

    public MediaStorage(@Value("${frameset.media-root}") Path root, Environment environment) {
        this.root = root;
        this.demoEnabled = environment.acceptsProfiles(Profiles.of("demo"));
    }

    /** 按业务目录和内容摘要存储原图，事务回滚时清理本次新建的文件。 */
    public String saveUpload(String folder, UploadedImage image) {
        String key = folder + "/" + image.filename();
        try (var stream = image.file().getInputStream()) {
            if (saveImport(key, stream) && TransactionSynchronizationManager.isSynchronizationActive()) {
                // 仅在首次落盘时登记回滚清理，不能删除去重命中的旧资源。
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status == STATUS_ROLLED_BACK) deleteImportQuietly(key);
                    }
                });
            }
            return key;
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "保存图片失败", error);
        }
    }

    private static final String UPLOAD_KEY = "(?:imports|references)/[a-f0-9]{64}\\.(?:jpg|png)";

    /**
     * 按内容哈希键保存导入的本地图片。
     * <p>采用“先写临时文件再原子移动”的策略，避免并发导入或写入中断导致产生半截损坏文件；
     * 若同哈希目标文件已存在则直接跳过（内容寻址去重）。</p>
     *
     * @param key     形如 {@code imports/<64位SHA-256>.(jpg|png)} 的存储键
     * @param content 图片二进制输入流
     * @return {@code true} 表示本次新落盘了文件；{@code false} 表示同哈希文件已存在（内容去重跳过）
     */
    public boolean saveImport(String key, InputStream content) throws IOException {
        if (!key.matches(UPLOAD_KEY)) {
            throw new IllegalArgumentException("Invalid import storage key");
        }
        var directory = Files.createDirectories(root.resolve(key).getParent()).toRealPath();
        // 校验解析符号链接后的真实路径仍在媒体根目录下，防止路径逃逸。
        if (!directory.startsWith(root.toRealPath())) {
            throw new IOException("Invalid import directory");
        }
        var destination = directory.resolve(Path.of(key).getFileName());
        if (Files.isRegularFile(destination, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return false;

        var staging = Files.createTempFile(directory, ".upload-", ".tmp");
        try {
            Files.copy(content, staging, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(staging, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException error) {
                // 部分文件系统不支持原子跨分区移动时退化为普通覆盖移动。
                Files.move(staging, destination, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } finally {
            Files.deleteIfExists(staging);
        }
    }

    /**
     * 事务回滚时静默清理本次新落盘的导入图片文件，避免磁盘遗留孤儿文件。
     */
    public void deleteImportQuietly(String key) {
        if (key == null || !key.matches(UPLOAD_KEY)) return;
        try {
            var actualRoot = root.toRealPath();
            var target = actualRoot.resolve(key).normalize();
            if (target.startsWith(actualRoot)) {
                Files.deleteIfExists(target);
            }
        } catch (IOException | InvalidPathException ignored) {
            // 回滚清理失败不覆盖主异常。
        }
    }

    /**
     * 向客户端输出图片响应（默认 {@code no-store}，适用于包含未发布草稿的后台预览）。
     */
    public ResponseEntity<Resource> serve(String remoteUrl, String key, String mimeType, boolean demo) {
        return respond(remoteUrl, key, mimeType, demo, false);
    }

    /**
     * 向公开客户端输出已发布作品图片：基于内容哈希的不可变本地图片启用 24 小时公共缓存与 ETag。
     */
    public ResponseEntity<Resource> servePublic(String remoteUrl, String key, String mimeType, boolean demo) {
        return respond(remoteUrl, key, mimeType, demo, true);
    }

    private ResponseEntity<Resource> respond(String remoteUrl, String key, String mimeType, boolean demo, boolean cacheable) {
        if (remoteUrl != null) {
            URI location;
            try {
                location = URI.create(remoteUrl);
            } catch (IllegalArgumentException ignored) {
                throw missing();
            }
            if (!"https".equalsIgnoreCase(location.getScheme()) || location.getHost() == null || location.getUserInfo() != null) {
                throw missing();
            }
            return ResponseEntity.status(HttpStatus.TEMPORARY_REDIRECT)
                    .location(location)
                    .cacheControl(CacheControl.noStore())
                    .header("Referrer-Policy", "no-referrer")
                    .build();
        }
        var stored = open(key, mimeType, demo);
        var builder = ResponseEntity.ok()
                .cacheControl(cacheable ? CacheControl.maxAge(Duration.ofDays(1)).cachePublic() : CacheControl.noStore())
                .contentType(stored.contentType())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox");
        if (cacheable && key != null && !key.isBlank()) {
            builder.eTag("\"" + key.replace("\"", "") + "\"");
        }
        return builder.body(stored.resource());
    }

    /** 读取已入库的本地图片，拒绝存储目录以外的路径。 */
    public Resource localImage(String key, String mimeType) {
        return open(key, mimeType, false).resource();
    }

    /**
     * 解析并打开本地图片资源（演示图片从 classpath 读取，正式图片校验真实路径在媒体根目录下）。
     */
    private StoredContent open(String key, String mimeType, boolean demo) {
        if (key == null || key.isBlank() || mimeType == null || mimeType.isBlank()) {
            throw missing();
        }
        try {
            var relative = Path.of(key).normalize();
            if (relative.isAbsolute() || relative.startsWith("..") || relative.toString().isEmpty()) {
                throw missing();
            }
            if (demo && demoEnabled) {
                var resource = new ClassPathResource(
                        "demo-media/" + relative.toString().replace('\\', '/'));
                if (resource.isReadable() && (IMAGE_TYPES.contains(mimeType) || mimeType.equals("image/svg+xml"))) {
                    return new StoredContent(resource, MediaType.parseMediaType(mimeType));
                }
                throw missing();
            }
            if (!IMAGE_TYPES.contains(mimeType)) {
                throw missing();
            }
            var actualRoot = root.toRealPath();
            var file = actualRoot.resolve(relative).toRealPath();
            if (file.startsWith(actualRoot) && Files.isRegularFile(file)) {
                return new StoredContent(new FileSystemResource(file), MediaType.parseMediaType(mimeType));
            }
            throw missing();
        } catch (IOException | InvalidPathException ignored) {
            throw missing();
        }
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "图片不存在");
    }

    /** 核验后的可读资源及实际媒体类型。 */
    private record StoredContent(Resource resource, MediaType contentType) {
    }
}
