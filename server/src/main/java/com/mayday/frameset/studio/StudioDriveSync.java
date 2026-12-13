package com.mayday.frameset.studio;

import java.util.List;
import java.util.UUID;

import com.mayday.frameset.media.MediaStorage;
import com.mayday.frameset.setting.StudioDriveSettings;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

/**
 * 后台生成壁纸异步同步至 Google 云盘的队列调度服务（tbl_studio_drive_upload）。
 * 负责在案例保存事务内入队、定时租约拉取上传、指数退避重试及手动重跑失败任务。
 */
@Service
public class StudioDriveSync {
    private final JdbcTemplate db;
    private final MediaStorage media;
    private final GoogleDriveClient drive;
    private final StudioDriveSettings settings;

    StudioDriveSync(JdbcTemplate db, MediaStorage media, GoogleDriveClient drive, StudioDriveSettings settings) {
        this.db = db;
        this.media = media;
        this.drive = drive;
        this.settings = settings;
    }

    /** 与案例写入使用同一事务，后台只读取已经提交的任务。 */
    public String enqueue(long caseId, String title) {
        if (!drive.configured()) return "not_connected";
        StudioDriveSettings.Connection connection;
        try {
            connection = settings.connection();
        } catch (ResponseStatusException ignored) {
            return "not_connected";
        }
        if (connection == null) return "not_connected";
        String filename = title.replaceAll("[\\p{Cntrl}<>:\"/\\\\|?*]", "_").strip();
        if (filename.codePointCount(0, filename.length()) > 160) filename = filename.substring(0, filename.offsetByCodePoints(0, 160));
        db.update("""
                INSERT INTO tbl_studio_drive_upload (case_id, folder_id, storage_key, mime_type, file_name)
                SELECT case_id, ?, storage_key, mime_type,
                       CONCAT(?, '-', case_id, CASE mime_type WHEN 'image/png' THEN '.png' ELSE '.jpg' END)
                FROM tbl_case_media WHERE case_id = ? AND position = 1 AND storage_key IS NOT NULL
                  AND mime_type IN ('image/png', 'image/jpeg')
                ON DUPLICATE KEY UPDATE case_id = VALUES(case_id)
                """, connection.folderId(), filename, caseId);
        return db.query("SELECT state FROM tbl_studio_drive_upload WHERE case_id = ?", (row, index) -> row.getString(1), caseId)
                .stream().findFirst().orElse(null);
    }

    /** 查询近期上传任务供后台查看。 */
    List<UploadView> recent() {
        return db.query("""
                SELECT case_id, file_name, state, drive_file_id, error_message, folder_id
                FROM tbl_studio_drive_upload ORDER BY case_id DESC LIMIT 8
                """, (row, index) -> new UploadView(row.getLong(1), row.getString(2), row.getString(3),
                row.getString(4), row.getString(5), row.getString(6)));
    }

    /** 将可重试的失败任务重新加入队列。 */
    void retry(long id) {
        var connection = settings.connection();
        if (!drive.configured() || connection == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "请先连接 Google 云盘。");
        }
        int updated = db.update("""
                UPDATE tbl_studio_drive_upload SET state = 'pending', attempts = 0, error_message = NULL,
                    try_after = CURRENT_TIMESTAMP(6), lease_token = NULL, lease_until = NULL
                WHERE case_id = ? AND folder_id = ? AND state = 'failed'
                """, id, connection.folderId());
        if (updated == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "这条任务已变更，或目标文件夹尚未连接。");
    }

    /** 领取并执行下一条云盘上传任务。 */
    @Scheduled(fixedDelay = 4000)
    void uploadNext() {
        if (!drive.configured()) return;
        StudioDriveSettings.Connection connection;
        try {
            connection = settings.connection();
        } catch (ResponseStatusException ignored) {
            return;
        }
        if (connection == null) return;
        var due = db.query("""
                SELECT case_id, storage_key, mime_type, file_name, drive_file_id, attempts
                FROM tbl_studio_drive_upload WHERE folder_id = ? AND state = 'pending'
                  AND try_after <= CURRENT_TIMESTAMP(6) AND (lease_until IS NULL OR lease_until < CURRENT_TIMESTAMP(6))
                ORDER BY try_after, case_id LIMIT 1
                """, (row, index) -> new Job(row.getLong(1), row.getString(2), row.getString(3),
                row.getString(4), row.getString(5), row.getInt(6)), connection.folderId());
        if (due.isEmpty()) return;
        Job job = due.getFirst();
        String lease = UUID.randomUUID().toString();
        int taken = db.update("""
                UPDATE tbl_studio_drive_upload SET lease_token = ?, lease_until = TIMESTAMPADD(MINUTE, 3, CURRENT_TIMESTAMP(6))
                WHERE case_id = ? AND state = 'pending' AND try_after <= CURRENT_TIMESTAMP(6)
                  AND (lease_until IS NULL OR lease_until < CURRENT_TIMESTAMP(6))
                """, lease, job.id());
        if (taken == 0) return;
        try {
            var image = media.localImage(job.storageKey(), job.mimeType());
            String access = drive.refresh(connection.refreshToken());
            String driveId = job.driveId();
            if (driveId == null) {
                driveId = drive.newFileId(access);
                if (db.update("UPDATE tbl_studio_drive_upload SET drive_file_id = ? WHERE case_id = ? AND lease_token = ?",
                        driveId, job.id(), lease) == 0) return;
            }
            drive.upload(driveId, connection.folderId(), job.name(), image, MediaType.parseMediaType(job.mimeType()), access);
            db.update("""
                    UPDATE tbl_studio_drive_upload SET state = 'synced', error_message = NULL, lease_token = NULL, lease_until = NULL
                    WHERE case_id = ? AND lease_token = ?
                    """, job.id(), lease);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            fail(job, lease, status == 429 || status >= 500,
                    status == 401 || status == 403 || status == 400 ? "Google 云盘授权或文件夹写入权限有误。"
                            : status == 404 ? "找不到 Google 云盘目标文件夹。" : "Google 云盘暂时无法接收图片。");
        } catch (ResourceAccessException ex) {
            fail(job, lease, true, "连接 Google 云盘超时。");
        } catch (ResponseStatusException ex) {
            boolean missing = ex.getStatusCode().value() == 404;
            fail(job, lease, !missing, missing ? "案例图片已不存在。" : "Google 云盘暂时无法接收图片。");
        } catch (RuntimeException ex) {
            fail(job, lease, true, "壁纸同步失败，请重试。");
        }
    }

    private void fail(Job job, String lease, boolean transientFailure, String message) {
        int attempts = job.attempts() + 1;
        db.update("""
                UPDATE tbl_studio_drive_upload SET state = ?, attempts = ?, error_message = ?,
                    try_after = TIMESTAMPADD(SECOND, ?, CURRENT_TIMESTAMP(6)), lease_token = NULL, lease_until = NULL
                WHERE case_id = ? AND lease_token = ?
                """, transientFailure && attempts < 3 ? "pending" : "failed", attempts, message, 20 * attempts, job.id(), lease);
    }

    /** 执行上传所需的本地图片与云盘文件信息。 */
    private record Job(long id, String storageKey, String mimeType, String name, String driveId, int attempts) {}
    /** 供后台展示的上传进度及失败原因。 */
    record UploadView(long caseId, String fileName, String state, String driveFileId, String errorMessage, String folderId) {}
}
