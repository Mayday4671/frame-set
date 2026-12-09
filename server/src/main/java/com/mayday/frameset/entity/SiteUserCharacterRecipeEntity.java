package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 用户收藏的角色合成组合实体，对应 {@code site_user_character_recipe} 表。
 */
@Data
@TableName("site_user_character_recipe")
public class SiteUserCharacterRecipeEntity {

    /** 组合主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 所属用户 ID */
    private Long userId;
    /** 组合自定义名称 */
    private String name;
    /** 选中的人像参考素材 ID */
    private Long portraitItemId;
    /** 选中的人像视角图片 URL */
    private String portraitImageUrl;
    /** 选中的服装参考素材 ID */
    private Long costumeItemId;
    /** 选中的服装视角图片 URL */
    private String costumeImageUrl;
    /** 选中的姿势参考素材 ID */
    private Long poseItemId;
    /** 选中的姿势视角图片 URL */
    private String poseImageUrl;
    /** 选中的画风键（默认 realistic） */
    private String styleKey;
    /** 用户手改的自定义提示词（为空表示使用默认生成配方） */
    private String customPrompt;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
