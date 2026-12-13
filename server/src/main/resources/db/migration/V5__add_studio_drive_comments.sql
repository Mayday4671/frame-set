-- V5: 为 Google 云盘同步队列与授权暂存表补齐表级与字段级中文 COMMENT

ALTER TABLE tbl_studio_drive_upload
    COMMENT = '后台 AI 合成台生成壁纸同步至 Google 云盘的异步上传队列',
    MODIFY COLUMN case_id BIGINT NOT NULL COMMENT '关联案例 ID（tbl_case_item.id，主键）',
    MODIFY COLUMN folder_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '目标 Google 云盘文件夹 ID',
    MODIFY COLUMN storage_key VARCHAR(500) NOT NULL COMMENT '待上传图片的本地媒体存储键',
    MODIFY COLUMN mime_type VARCHAR(50) NOT NULL COMMENT '待上传图片的 MIME 类型（image/png 或 image/jpeg）',
    MODIFY COLUMN file_name VARCHAR(200) NOT NULL COMMENT '上传到 Google 云盘后的目标文件名',
    MODIFY COLUMN drive_file_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '同步成功后 Google 云盘返回的文件 ID',
    MODIFY COLUMN state VARCHAR(16) CHARACTER SET ascii NOT NULL DEFAULT 'pending' COMMENT '任务状态（pending 待上传 / synced 已同步 / failed 失败）',
    MODIFY COLUMN attempts INT NOT NULL DEFAULT 0 COMMENT '已尝试上传次数',
    MODIFY COLUMN try_after DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '下次允许拉取重试的时间（指数退避）',
    MODIFY COLUMN lease_token CHAR(36) CHARACTER SET ascii NULL COMMENT '当前执行节点的租约令牌 UUID',
    MODIFY COLUMN lease_until DATETIME(6) NULL COMMENT '当前上传租约的过期时间',
    MODIFY COLUMN error_message VARCHAR(200) NULL COMMENT '最近一次上传失败的中文错误摘要';

ALTER TABLE tbl_studio_drive_authorization
    COMMENT = '后台 Google 云盘 OAuth 授权握手临时状态暂存表',
    MODIFY COLUMN setup_id CHAR(43) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '授权会话唯一标识（对应 HttpOnly Cookie，主键）',
    MODIFY COLUMN administrator VARCHAR(100) COLLATE utf8mb4_bin NOT NULL COMMENT '发起授权的管理员用户名',
    MODIFY COLUMN phase VARCHAR(12) CHARACTER SET ascii NOT NULL COMMENT '授权阶段（authorize 待回调 / choose 待选文件夹）',
    MODIFY COLUMN sealed_data TEXT NOT NULL COMMENT 'AES-GCM 加密封装的 PKCE 校验码或临时令牌数据',
    MODIFY COLUMN expires_at DATETIME(6) NOT NULL COMMENT '临时授权记录过期时间';
