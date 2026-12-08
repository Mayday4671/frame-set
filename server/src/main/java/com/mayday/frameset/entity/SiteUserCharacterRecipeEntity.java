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

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String name;
    private Long portraitItemId;
    private String portraitImageUrl;
    private Long costumeItemId;
    private String costumeImageUrl;
    private Long poseItemId;
    private String poseImageUrl;
    private String styleKey;
    private String customPrompt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
