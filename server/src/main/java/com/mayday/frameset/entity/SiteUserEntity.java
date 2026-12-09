package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.ToString;

/**
 * 前台站点用户实体，对应 {@code tbl_user_account} 表。
 */
@Data
@TableName("tbl_user_account")
public class SiteUserEntity {

    /** 用户主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 归一化后的绑定邮箱（全局唯一） */
    private String email;
    /** BCrypt 密码哈希（仅 Google 登录用户可为空） */
    @ToString.Exclude
    private String passwordHash;
    /** Google OIDC 账号唯一标识 sub */
    private String googleSubject;
    /** 账号是否正常启用 */
    private Boolean enabled;
    /** 会话版本号（停用账号时递增以立即踢出旧会话） */
    private Integer sessionVersion;
    /** 账号注册时间 */
    private LocalDateTime createdAt;
    /** 用户自定义昵称 */
    private String displayName;
    /** 用户个人简介 */
    private String bio;
    /** 重编码后的 384x384 自定义 JPEG 头像二进制数据 */
    @ToString.Exclude
    private byte[] avatarBytes;
    /** 自定义头像版本号（用于刷新头像缓存） */
    private Long avatarVersion;
    /** Google 账号头像链接 */
    private String googleAvatarUrl;
    /** 未上传自定义头像时是否展示 Google 头像 */
    private Boolean showGoogleAvatar;
}
