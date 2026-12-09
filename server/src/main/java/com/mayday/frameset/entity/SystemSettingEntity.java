package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 全局系统配置实体，对应 {@code tbl_sys_config} 表。
 * <p>采用键值对持久化，配合后端配置元数据注册表支持动态扩展各类全局开关与参数。</p>
 */
@Data
@TableName("tbl_sys_config")
public class SystemSettingEntity {

    /** 全局配置唯一键（如 {@code security.login_captcha_admin}） */
    @TableId(value = "setting_key", type = IdType.INPUT)
    private String settingKey;
    /** 所属配置分组标识（如 {@code security}） */
    private String settingGroup;
    /** 值类型（{@code BOOLEAN} / {@code INTEGER} / {@code STRING} / {@code SELECT}） */
    private String valueType;
    /** 持久化存储的配置字符串值 */
    private String settingValue;
    /** 最近一次修改该配置项的管理员用户名 */
    private String updatedBy;
    /** 最近一次修改时间 */
    private LocalDateTime updatedAt;
}
