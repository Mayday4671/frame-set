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

/**
 * 素材导入包解析与安全校验组件。
 * <p>负责反序列化 {@code manifest.json}、校验图片附件的真实格式与像素尺寸、核对清单引用完整性，
 * 并基于清单原文与所有附件 SHA-256 计算批次幂等指纹。</p>
 */
@Component
class ImportFiles {
    /** 仅允许合法 FQDN 域名作为外链图片主机，拒绝裸 IP 与非法主机名 */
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

    /**
     * 读取并完整校验上传的清单文件及附带本地图片，返回可直接入库的批次对象与幂等指纹。
     *
     * @param allowPromptOnly 是否允许本次请求包含纯提示词（仅手动单条新增开启，批量导入关闭）
     */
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

            // 将清单字节与按文件名排序后的附件哈希依次摘要，生成可复现的批次幂等指纹。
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

    /**
     * 校验远程图片直链仅允许公开 HTTPS 443 域名且排除内网/保留后缀，防止 SSRF 与内网地址泄漏。
     */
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
            // 非法格式与受限地址返回同一提示，避免暴露校验细节。
        }
        throw invalid("远程图片须使用公开的 HTTPS 图片直链");
    }

    /**
     * 解析并校验上传图片的真实文件头（仅允许 JPG/PNG 且与后缀一致）、分辨率上限（2400 万像素），
     * 并通过降采样解码验证图片体未损坏，最后计算 SHA-256 哈希。
     */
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
