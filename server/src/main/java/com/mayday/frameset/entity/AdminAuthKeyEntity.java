package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.ToString;

/**
 * 后台令牌签名密钥实体（单例主键 id = 1），对应 {@code tbl_sys_auth_key} 表。
 */
@Data
@TableName("tbl_sys_auth_key")
public class AdminAuthKeyEntity {

    /** 固定单例主键（恒为 1） */
    @TableId(type = IdType.INPUT)
    private Integer id;
    /** Access JWT HS256 签名密钥（32 字节随机数） */
    @ToString.Exclude
    private byte[] signingKey;
    /** Refresh Token HMAC-SHA256 派生密钥（32 字节随机数） */
    @ToString.Exclude
    private byte[] refreshKey;
}
