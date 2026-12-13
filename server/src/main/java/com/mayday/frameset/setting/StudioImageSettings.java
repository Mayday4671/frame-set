package com.mayday.frameset.setting;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.entity.SystemSettingEntity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * 后台 AI 合成台生图服务商配置与 AES-GCM 密钥托管服务。
 * 负责校验上游公网 HTTPS 接口地址并加密保存各服务商的 API Key、接口根路径与模型 ID。
 */
@Service
public class StudioImageSettings {
    private static final List<String> PROVIDERS = List.of("openai", "gemini", "qwen", "doubao", "pixai");
    private static final String PREFIX = "studio.image_provider.";
    private static final int NONCE_BYTES = 12;
    private final SecureRandom random = new SecureRandom();
    private final SystemSettingMapper mapper;
    private final ObjectMapper json;
    private final String encodedMasterKey;

    StudioImageSettings(SystemSettingMapper mapper, ObjectMapper json,
                        @Value("${FRAMESET_STUDIO_ENCRYPTION_KEY:}") String encodedMasterKey) {
        this.mapper = mapper;
        this.json = json;
        this.encodedMasterKey = encodedMasterKey;
    }

    /** 列出已脱敏的服务商配置。 */
    public List<ProfileView> profiles() {
        return mapper.selectList(Wrappers.<SystemSettingEntity>lambdaQuery()
                        .eq(SystemSettingEntity::getSettingGroup, "studio-images")
                        .orderByAsc(SystemSettingEntity::getSettingKey)).stream()
                .filter(row -> row.getSettingKey().startsWith(PREFIX))
                .map(row -> decrypt(row.getSettingKey(), row.getSettingValue()).view())
                .toList();
    }

    /** 读取指定服务商配置。 */
    public Credential get(String provider) {
        String key = settingKey(provider);
        var row = mapper.selectById(key);
        if (row == null) throw new ResponseStatusException(HttpStatus.CONFLICT, "请先保存该服务商的后台生图配置。");
        return decrypt(key, row.getSettingValue());
    }

    /** 保存生图配置并返回脱敏视图。 */
    @Transactional
    public ProfileView save(String provider, String rawEndpoint, String rawModel, String rawApiKey, String username) {
        String key = settingKey(provider);
        String endpoint = normalizeEndpoint(rawEndpoint);
        String model = rawModel.strip();
        if (model.isEmpty() || model.chars().anyMatch(Character::isISOControl)) throw invalid("请输入有效的模型 ID。");
        String apiKey = SystemSettings.stripInvisibleWhitespace(rawApiKey);
        if (apiKey.isEmpty()) {
            var previous = mapper.selectOne(Wrappers.<SystemSettingEntity>lambdaQuery()
                    .eq(SystemSettingEntity::getSettingKey, key).last("FOR UPDATE"));
            if (previous == null) throw invalid("请填写 API Key。");
            var stored = decrypt(key, previous.getSettingValue());
            if (!stored.endpoint().equals(endpoint)) throw invalid("更改接口地址时，请为新地址填写 API Key。");
            apiKey = stored.apiKey();
        }
        if (!apiKey.matches("[\\x21-\\x7E]{1,512}")) throw invalid("API Key 格式无效。");

        var credential = new Credential(provider, endpoint, model, apiKey);
        var row = new SystemSettingEntity();
        row.setSettingKey(key);
        row.setSettingGroup("studio-images");
        row.setValueType("SECRET");
        row.setSettingValue(encrypt(key, credential));
        row.setUpdatedBy(username);
        row.setUpdatedAt(LocalDateTime.now());
        mapper.upsertSetting(row);
        return credential.view();
    }

    private static String settingKey(String provider) {
        if (!PROVIDERS.contains(provider)) throw invalid("该服务商不支持后台保存密钥。");
        return PREFIX + provider;
    }

    private static String normalizeEndpoint(String value) {
        try {
            URI uri = URI.create(value.strip());
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getHost().toLowerCase(Locale.ROOT).matches("(?:[a-z0-9-]+\\.)+[a-z]{2,}")
                    && (uri.getPort() == -1 || uri.getPort() > 0 && uri.getPort() <= 65535)
                    && uri.getRawUserInfo() == null && uri.getRawQuery() == null && uri.getRawFragment() == null
                    && uri.getRawPath().matches("(?:/[a-zA-Z0-9._~-]+)*/?")
                    && uri.normalize().getRawPath().equals(uri.getRawPath())
                    && Arrays.stream(uri.getRawPath().split("/")).noneMatch(segment -> segment.equals("..") || segment.equals("."))) {
                String port = uri.getPort() == -1 || uri.getPort() == 443 ? "" : ":" + uri.getPort();
                return "https://" + uri.getHost().toLowerCase(Locale.ROOT) + port + uri.getRawPath().replaceFirst("/+$", "");
            }
        } catch (IllegalArgumentException ignored) {
            // 不将用户输入的接口地址写入错误响应或日志，避免泄漏敏感参数。
        }
        throw invalid("后台接口地址须使用公网 HTTPS 域名，并指向服务商的 API 根路径。");
    }

    private String encrypt(String key, Credential credential) {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, key, nonce).doFinal(json.writeValueAsBytes(credential));
            return "v1:" + Base64.getEncoder().encodeToString(nonce) + ':' + Base64.getEncoder().encodeToString(encrypted);
        } catch (GeneralSecurityException | java.io.IOException ex) {
            throw unavailable();
        }
    }

    private Credential decrypt(String key, String value) {
        try {
            String[] parts = value.split(":", 3);
            if (parts.length != 3 || !parts[0].equals("v1")) throw unavailable();
            byte[] nonce = Base64.getDecoder().decode(parts[1]);
            if (nonce.length != NONCE_BYTES) throw unavailable();
            byte[] clear = cipher(Cipher.DECRYPT_MODE, key, nonce).doFinal(Base64.getDecoder().decode(parts[2]));
            return json.readValue(clear, Credential.class);
        } catch (GeneralSecurityException | java.io.IOException | IllegalArgumentException ex) {
            throw unavailable();
        }
    }

    private Cipher cipher(int mode, String key, byte[] nonce) throws GeneralSecurityException {
        byte[] master;
        try {
            master = Base64.getDecoder().decode(encodedMasterKey.strip());
        } catch (IllegalArgumentException ex) {
            throw unavailable();
        }
        if (master.length != 32) throw unavailable();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(master, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(key.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "后台生图密钥暂不可用，请检查服务器加密主密钥配置。");
    }

    /** 可向管理页面展示的服务商配置。 */
    public record ProfileView(String provider, String endpoint, String model) {}

    /** 仅供服务端转发请求使用的凭据。 */
    public record Credential(String provider, String endpoint, String model, String apiKey) {
        /** 生成不含密钥原文的配置摘要。 */
        ProfileView view() { return new ProfileView(provider, endpoint, model); }
    }
}
