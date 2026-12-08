package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 作品标签字典实体，对应 {@code tag} 表。
 */
@Data
@TableName("tag")
public class TagEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String slug;
    private String name;
    private Integer sortOrder;
    private Boolean enabled;
}
