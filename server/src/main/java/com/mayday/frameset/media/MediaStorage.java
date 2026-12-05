package com.mayday.frameset.media;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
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
import org.springframework.web.server.ResponseStatusException;

@Component
public class MediaStorage {

    private static final Set<String> IMAGE_TYPES = Set.of(
            "image/jpeg", "image/png", "image/webp", "image/avif", "image/gif");
    private final Path root;
    private final boolean demoEnabled;

    public MediaStorage(@Value("${frameset.media-root}") Path root, Environment environment) {
        this.root = root;
        this.demoEnabled = environment.acceptsProfiles(Profiles.of("demo"));
    }

    public void saveImport(String key, InputStream content) throws IOException {
        if (!key.matches("imports/[a-f0-9]{64}\\.(?:jpg|png)")) {
            throw new IllegalArgumentException("Invalid import storage key");
        }
        var directory = Files.createDirectories(root.resolve("imports")).toRealPath();
        if (!directory.startsWith(root.toRealPath())) {
            throw new IOException("Invalid import directory");
        }
        var destination = directory.resolve(Path.of(key).getFileName());
        if (Files.isRegularFile(destination, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return;

        var staging = Files.createTempFile(directory, ".upload-", ".tmp");
        try {
            Files.copy(content, staging, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(staging, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException error) {
                Files.move(staging, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(staging);
        }
    }

    public ResponseEntity<Resource> serve(String remoteUrl, String key, String mimeType, boolean demo) {
        if (remoteUrl != null) {
            return ResponseEntity.status(HttpStatus.TEMPORARY_REDIRECT)
                    .location(URI.create(remoteUrl))
                    .cacheControl(CacheControl.noStore())
                    .header("Referrer-Policy", "no-referrer")
                    .build();
        }
        var stored = open(key, mimeType, demo);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(stored.contentType())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .body(stored.resource());
    }

    private StoredContent open(String key, String mimeType, boolean demo) {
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

    private record StoredContent(Resource resource, MediaType contentType) {
    }
}
