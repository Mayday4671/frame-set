package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 参考素材多视角/变体图片实体（联合主键 item_id + position），对应 {@code reference_image} 表。
 */
@Data
@TableName("reference_image")
public class ReferenceImageEntity {

    /** 所属参考素材 ID（关联 reference_item.id） */
    private Long itemId;
    /** 图片顺序（从 1 开始） */
    private Integer position;
    /** 高清原图访问链接 */
    private String url;
    /** 列表缩略图链接 */
    private String thumbnailUrl;
    /** 图像变体类型（reference/mannequin/depth） */
    private String variant;
    /** 机位视角（front/top/low/side/three-quarter/back） */
    private String cameraView;
    /** 图片替代文本 */
    private String alt;
    /** 图片像素宽度 */
    private Integer width;
    /** 图片像素高度 */
    private Integer height;
}
