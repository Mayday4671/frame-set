package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 作品来源字典实体，对应 {@code source_dict} 表。
 */
@Data
@TableName("source_dict")
public class SourceDictEntity {

    @TableId(type = IdType.INPUT)
    private String slug;
    private String name;
    private Integer sortOrder;
    private Boolean enabled;
}
