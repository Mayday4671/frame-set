package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 创作模型字典实体，对应 {@code model_dict} 表。
 */
@Data
@TableName("model_dict")
public class ModelDictEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String slug;
    private String name;
    private Integer sortOrder;
    private Boolean enabled;
}
