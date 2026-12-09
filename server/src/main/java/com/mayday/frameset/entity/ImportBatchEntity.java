package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 素材导入批次实体，对应 {@code tbl_case_import} 表。
 */
@Data
@TableName("tbl_case_import")
public class ImportBatchEntity {

    /** 批次主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 清单与附件内容的 SHA-256 幂等指纹 */
    private String fingerprint;
    /** 本批导入来源字典编码 */
    private String sourceKey;
    /** 本批导入来源名称快照 */
    private String sourceName;
    /** 清单内声明的案例总条数 */
    private Integer totalCases;
    /** 实际新增入库的案例条数（不含重复跳过） */
    private Integer importedCases;
    /** 批次是否已完成全部入库提交 */
    private Boolean complete;
    /** 执行导入的管理员用户名 */
    private String createdBy;
    /** 批次创建时间 */
    private LocalDateTime createdAt;
}
