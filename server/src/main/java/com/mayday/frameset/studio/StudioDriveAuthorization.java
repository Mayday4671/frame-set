package com.mayday.frameset.studio;

import com.mayday.frameset.setting.StudioDriveSettings;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Google 云盘 OAuth 授权临时状态存储服务（tbl_studio_drive_authorization），
 * 负责 PKCE 校验码与待选文件夹阶段令牌的加密暂存、一次性消费与过期清理。
 */
@Service
class StudioDriveAuthorization {
    static final int LIFETIME_SECONDS = 600;
    private final JdbcTemplate db;
    private final StudioDriveSettings secrets;

    StudioDriveAuthorization(JdbcTemplate db, StudioDriveSettings secrets) {
        this.db = db;
        this.secrets = secrets;
    }

    void start(String setupId, String administrator, String verifier) {
        store(setupId, administrator, "authorize", verifier);
    }

    String consumeVerifier(String setupId, String administrator) {
        String verifier = lookup(setupId, administrator, "authorize", String.class);
        if (verifier == null) return null;
        int removed = db.update("""
                DELETE FROM tbl_studio_drive_authorization
                WHERE setup_id = ? AND administrator = ? AND phase = 'authorize' AND expires_at > CURRENT_TIMESTAMP(6)
                """, setupId, administrator);
        return removed == 1 ? verifier : null;
    }

    void grant(String setupId, String administrator, GoogleDriveClient.Token token) {
        store(setupId, administrator, "choose", token);
    }

    GoogleDriveClient.Token grant(String setupId, String administrator) {
        return lookup(setupId, administrator, "choose", GoogleDriveClient.Token.class);
    }

    void clear(String setupId, String administrator) {
        if (setupId == null) return;
        db.update("DELETE FROM tbl_studio_drive_authorization WHERE setup_id = ? AND administrator = ?", setupId, administrator);
    }

    private void store(String setupId, String administrator, String phase, Object value) {
        db.update("""
                INSERT INTO tbl_studio_drive_authorization (setup_id, administrator, phase, sealed_data, expires_at)
                VALUES (?, ?, ?, ?, TIMESTAMPADD(SECOND, ?, CURRENT_TIMESTAMP(6)))
                """, setupId, administrator, phase, secrets.sealPending(value), LIFETIME_SECONDS);
    }

    private <T> T lookup(String setupId, String administrator, String phase, Class<T> type) {
        if (setupId == null) return null;
        return db.query("""
                SELECT sealed_data FROM tbl_studio_drive_authorization
                WHERE setup_id = ? AND administrator = ? AND phase = ? AND expires_at > CURRENT_TIMESTAMP(6)
                """, (rs, row) -> secrets.openPending(rs.getString(1), type), setupId, administrator, phase)
                .stream().findFirst().orElse(null);
    }

    @Scheduled(initialDelay = 300_000, fixedDelay = 300_000)
    void removeExpired() {
        db.update("DELETE FROM tbl_studio_drive_authorization WHERE expires_at <= CURRENT_TIMESTAMP(6)");
    }
}
