package com.mayday.frameset.reference;

import com.mayday.frameset.media.MediaStorage;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** 仅允许读取仍归属于该素材的图片，草稿使用后台认证接口。 */
@RestController
class ReferenceMediaController {
    private static final String FILE = "[a-f0-9]{64}\\.(?:jpg|png)";
    static final String LOCAL_URL = "/api/(?:admin|v1)/references/[1-9][0-9]*/images/" + FILE;
    private final ReferenceImageMapper images;
    private final MediaStorage media;

    ReferenceMediaController(ReferenceImageMapper images, MediaStorage media) {
        this.images = images;
        this.media = media;
    }

    static String url(long id, String file) {
        return "/api/v1/references/" + id + "/images/" + file;
    }

    static String mime(String file) {
        return file.endsWith(".png") ? "image/png" : "image/jpeg";
    }

    @GetMapping("/api/admin/references/{id}/images/{file}")
    ResponseEntity<Resource> preview(@PathVariable long id, @PathVariable String file) {
        return serve(id, file, true);
    }

    @GetMapping("/api/v1/references/{id}/images/{file}")
    ResponseEntity<Resource> published(@PathVariable long id, @PathVariable String file) {
        return serve(id, file, false);
    }

    private ResponseEntity<Resource> serve(long id, String file, boolean admin) {
        if (!file.matches(FILE) || !images.canRead(id, url(id, file), admin)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "图片不存在");
        }
        return media.serve(null, "references/" + file, mime(file), false);
    }
}
