package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 素材导入批次实体，对应 {@code import_batch} 表。
 */
@Data
@TableName("import_batch")
public class ImportBatchEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String fingerprint;
    private String sourceKey;
    private String sourceName;
    private Integer totalCases;
    private Integer importedCases;
    private Boolean complete;
    private String createdBy;
    private LocalDateTime createdAt;
}
