package com.mayday.frameset.admin;

import java.io.IOException;
import java.net.URI;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.media.UploadedImage;
import jakarta.validation.Validator;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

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

    ImportFiles(ObjectMapper json, Validator validator) {
        this.json = json;
        this.validator = validator;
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
            if (manifest.cases().size() > 40) throw invalid("每批最多导入 40 条案例");

            var assets = new TreeMap<String, UploadedImage>();
            for (var file : files == null ? List.<MultipartFile>of() : files) {
                var name = file.getOriginalFilename();
                if (name == null || !name.matches("(?i)[a-z0-9][a-z0-9._-]{0,117}\\.(?:jpe?g|png)")) {
                    throw invalid("图片文件名格式有误");
                }
                if (assets.containsKey(name)) throw invalid("图片文件名重复：" + name);
                assets.put(name, UploadedImage.inspect(file, name));
            }
            var unused = new HashSet<>(assets.keySet());
            for (var item : manifest.cases()) {
                if (item.promptOnly() && !allowPromptOnly) throw invalid("请在新增案例中录入纯提示词");
                if (item.promptOnly() && !item.images().isEmpty()) throw invalid("纯提示词不能包含图片");
                if (!item.promptOnly() && item.images().isEmpty()) throw invalid("请添加至少一张图片");
                if (item.prompt().original().isBlank()) {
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
                    if (asset.width() != image.width() || asset.height() != image.height()) {
                        throw invalid("清单尺寸与文件尺寸不一致：" + image.file());
                    }
                }
            }
            if (!unused.isEmpty()) throw invalid("存在未在清单中引用的图片：" + unused.stream().sorted().findFirst().orElseThrow());

            // 将清单字节与按文件名排序后的附件哈希依次摘要，生成可复现的批次幂等指纹。
            var hash = UploadedImage.digest();
            hash.update(raw);
            for (var asset : assets.values()) {
                hash.update(HexFormat.of().parseHex(asset.sha256()));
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


    static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    /** 已通过校验的清单、附件索引与批次指纹。 */
    record Batch(ImportManifest manifest, Map<String, UploadedImage> assets, String fingerprint) {}
}
