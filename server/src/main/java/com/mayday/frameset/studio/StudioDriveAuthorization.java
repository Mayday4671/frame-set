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

    /** 保存绑定管理员的短期授权校验信息。 */
    void start(String setupId, String administrator, String verifier) {
        store(setupId, administrator, "authorize", verifier);
    }

    /** 以删除成功作为唯一消费凭据的条件，阻止并发回调重复使用。 */
    String consumeVerifier(String setupId, String administrator) {
        String verifier = lookup(setupId, administrator, "authorize", String.class);
        if (verifier == null) return null;
        int removed = db.update("""
                DELETE FROM tbl_studio_drive_authorization
                WHERE setup_id = ? AND administrator = ? AND phase = 'authorize' AND expires_at > CURRENT_TIMESTAMP(6)
                """, setupId, administrator);
        return removed == 1 ? verifier : null;
    }

    /** 暂存授权结果，等待管理员选择目录。 */
    void grant(String setupId, String administrator, GoogleDriveClient.Token token) {
        store(setupId, administrator, "choose", token);
    }

    /** 读取当前管理员尚未过期的临时授权。 */
    GoogleDriveClient.Token grant(String setupId, String administrator) {
        return lookup(setupId, administrator, "choose", GoogleDriveClient.Token.class);
    }

    /** 清除指定授权流程的临时数据。 */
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

    /** 定时回收已过期的授权记录。 */
    @Scheduled(initialDelay = 300_000, fixedDelay = 300_000)
    void removeExpired() {
        db.update("DELETE FROM tbl_studio_drive_authorization WHERE expires_at <= CURRENT_TIMESTAMP(6)");
    }
}
