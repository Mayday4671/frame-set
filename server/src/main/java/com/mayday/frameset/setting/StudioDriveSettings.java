package com.mayday.frameset.setting;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.entity.SystemSettingEntity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * 后台 Google 云盘同步连接配置与 AES-GCM 密钥封装服务。
 * 负责加密存储云盘刷新令牌与目标文件夹信息，以及授权握手期间临时状态的加解密。
 */
@Service
public class StudioDriveSettings {
    private static final String KEY = "studio.drive.connection";
    private final SecureRandom random = new SecureRandom();
    private final SystemSettingMapper mapper;
    private final ObjectMapper json;
    private final String master;

    StudioDriveSettings(SystemSettingMapper mapper, ObjectMapper json,
                        @Value("${FRAMESET_STUDIO_ENCRYPTION_KEY:}") String master) {
        this.mapper = mapper;
        this.json = json;
        this.master = master.strip();
    }

    public boolean connected() { return mapper.selectById(KEY) != null; }

    public Connection connection() {
        var row = mapper.selectById(KEY);
        return row == null ? null : open(row.getSettingValue(), KEY, Connection.class);
    }

    public void connect(Connection connection, String administrator) {
        var row = new SystemSettingEntity();
        row.setSettingKey(KEY);
        row.setSettingGroup("studio-drive");
        row.setValueType("SECRET");
        row.setSettingValue(seal(connection, KEY));
        row.setUpdatedBy(administrator);
        row.setUpdatedAt(LocalDateTime.now());
        mapper.upsertSetting(row);
    }

    public void disconnect() { mapper.deleteById(KEY); }

    public String sealPending(Object value) { return seal(value, KEY + ".pending"); }

    public <T> T openPending(String value, Class<T> type) { return open(value, KEY + ".pending", type); }

    private String seal(Object value, String context) {
        byte[] nonce = new byte[12];
        random.nextBytes(nonce);
        try {
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, context, nonce).doFinal(json.writeValueAsBytes(value));
            return Base64.getEncoder().encodeToString(nonce) + ':' + Base64.getEncoder().encodeToString(encrypted);
        } catch (GeneralSecurityException | IOException | IllegalArgumentException e) {
            throw unavailable();
        }
    }

    private <T> T open(String value, String context, Class<T> type) {
        try {
            String[] parts = value.split(":", 2);
            if (parts.length != 2) throw unavailable();
            byte[] nonce = Base64.getDecoder().decode(parts[0]);
            if (nonce.length != 12) throw unavailable();
            return json.readValue(cipher(Cipher.DECRYPT_MODE, context, nonce)
                    .doFinal(Base64.getDecoder().decode(parts[1])), type);
        } catch (GeneralSecurityException | IOException | IllegalArgumentException e) {
            throw unavailable();
        }
    }

    private Cipher cipher(int mode, String context, byte[] nonce) throws GeneralSecurityException {
        byte[] key = Base64.getDecoder().decode(master);
        if (key.length != 32) throw unavailable();
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Google 云盘授权数据暂不可用，请检查服务器加密主密钥。");
    }

    public record Connection(String folderId, String refreshToken, String folderName) {}
}
