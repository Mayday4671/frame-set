package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 前台站点用户实体，对应 {@code site_user} 表。
 */
@Data
@TableName("site_user")
public class SiteUserEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String email;
    private String passwordHash;
    private String googleSubject;
    private Boolean enabled;
    private Integer sessionVersion;
    private LocalDateTime createdAt;
    private String displayName;
    private String bio;
    private byte[] avatarBytes;
    private Long avatarVersion;
    private String googleAvatarUrl;
    private Boolean showGoogleAvatar;
}
