package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 参考素材多视角/变体图片实体（联合主键 item_id + position），对应 {@code reference_image} 表。
 */
@Data
@TableName("reference_image")
public class ReferenceImageEntity {

    private Long itemId;
    private Integer position;
    private String url;
    private String thumbnailUrl;
    private String variant;
    private String cameraView;
    private String alt;
    private Integer width;
    private Integer height;
}
