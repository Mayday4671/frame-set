package com.mayday.frameset.admin;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import com.mayday.frameset.LocalTestMode;

@Component
class ImportFiles {
    private static final Pattern REMOTE_HOST = Pattern.compile(
            "(?i)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]{1,62}");

    private final ObjectMapper json;
    private final Validator validator;
    private final LocalTestMode testMode;

    ImportFiles(ObjectMapper json, Validator validator, LocalTestMode testMode) {
        this.json = json;
        this.validator = validator;
        this.testMode = testMode;
    }

    Batch read(MultipartFile manifestFile, List<MultipartFile> files, boolean allowPromptOnly) {
        try {
            byte[] raw = manifestFile.getBytes();
            if (raw.length > 3 * 1024 * 1024) throw invalid("manifest.json 超过 3 MiB");
            var manifest = json.readerFor(ImportManifest.class)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .<ImportManifest>readValue(raw);
            if (manifest == null) throw invalid("manifest.json 缺少内容");
            var errors = validator.validate(manifest).stream()
                    .map(error -> error.getPropertyPath() + " " + error.getMessage())
                    .sorted().limit(5).toList();
            if (!errors.isEmpty()) throw invalid(String.join("、", errors));
            if (!testMode.enabled() && manifest.cases().size() > 40) throw invalid("每批最多导入 40 条案例");

            var assets = new TreeMap<String, Asset>();
            for (var file : files == null ? List.<MultipartFile>of() : files) {
                var name = file.getOriginalFilename();
                if (name == null || !name.matches("(?i)[a-z0-9][a-z0-9._-]{0,117}\\.(?:jpe?g|png)")) {
                    throw invalid("图片文件名格式有误");
                }
                if (assets.containsKey(name)) throw invalid("图片文件名重复：" + name);
                assets.put(name, inspect(file, name));
            }
            var unused = new HashSet<>(assets.keySet());
            for (var item : manifest.cases()) {
                if (item.promptOnly() && !allowPromptOnly) throw invalid("请在新增案例中录入纯提示词");
                if (item.promptOnly() && !item.images().isEmpty()) throw invalid("纯提示词不能包含图片");
                if (!item.promptOnly() && item.images().isEmpty()) throw invalid("请添加至少一张图片");
                if (!testMode.enabled() && item.prompt().original().isBlank()) {
                    throw invalid("请填写案例提示词原文：" + item.title());
                }
                var used = new HashSet<String>();
                var remote = new HashSet<String>();
                for (var image : item.images()) {
                    if (image.prompt() != null && image.prompt().original().isBlank()) {
                        throw invalid("请填写独立图片提示词的原文：" + item.title());
                    }
                    if ((image.file() == null) == (image.url() == null)) {
                        throw invalid("每张图须填写一个本地文件名或远程图片直链");
                    }
                    if ((long) image.width() * image.height() > 24000000) {
                        throw invalid("图片像素尺寸过大：" + item.title());
                    }
                    if (image.url() != null) {
                        validateRemoteAddress(image.url());
                        if (!remote.add(image.url())) throw invalid("同一案例重复引用远程图片：" + item.title());
                        continue;
                    }
                    var asset = assets.get(image.file());
                    if (asset == null) throw invalid("缺少图片：" + image.file());
                    unused.remove(image.file());
                    if (!used.add(image.file())) throw invalid("同一案例重复引用图片：" + image.file());
                    if (asset.width != image.width() || asset.height != image.height()) {
                        throw invalid("清单尺寸与文件尺寸不一致：" + image.file());
                    }
                }
            }
            if (!unused.isEmpty()) throw invalid("存在未在清单中引用的图片：" + unused.stream().sorted().findFirst().orElseThrow());

            var hash = digest();
            hash.update(raw);
            for (var asset : assets.values()) {
                hash.update(HexFormat.of().parseHex(asset.sha256));
            }
            return new Batch(manifest, assets, HexFormat.of().formatHex(hash.digest()));
        } catch (IOException error) {
            throw invalid("无法读取清单或图片，请检查文件内容");
        }
    }

    static void validateRemoteAddress(String value) {
        try {
            var url = URI.create(value);
            var host = url.getHost();
            if ("https".equalsIgnoreCase(url.getScheme()) && host != null && REMOTE_HOST.matcher(host).matches()
                    && url.getUserInfo() == null && url.getFragment() == null
                    && (url.getPort() == -1 || url.getPort() == 443)
                    && url.getPath() != null && url.getPath().length() > 1
                    && !host.toLowerCase(Locale.ROOT).matches(".*\\.(?:localhost|local|internal|lan|test|invalid|onion)")) return;
        } catch (IllegalArgumentException ignored) {
            // Malformed addresses receive the same response as unsupported addresses.
        }
        throw invalid("远程图片须使用公开的 HTTPS 图片直链");
    }

    private Asset inspect(MultipartFile file, String name) throws IOException {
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
                return new Asset(file, width, height, hash, jpeg ? "jpg" : "png", jpeg ? "image/jpeg" : "image/png");
            } finally {
                reader.dispose();
            }
        }
    }

    static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    record Batch(ImportManifest manifest, Map<String, Asset> assets, String fingerprint) {
    }

    record Asset(MultipartFile file, int width, int height, String sha256, String extension, String type) {
        String storageKey() {
            return "imports/" + sha256 + "." + extension;
        }
    }
}
