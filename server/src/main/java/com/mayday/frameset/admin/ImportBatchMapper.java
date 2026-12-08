package com.mayday.frameset.admin;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mayday.frameset.entity.ImportBatchEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 素材导入批次 Mapper，单表基础操作复用 {@link BaseMapper}，复杂查询与行锁 SQL 位于 AdminImportMapper.xml。
 */
@Mapper
interface ImportBatchMapper extends BaseMapper<ImportBatchEntity> {

    void insertIgnore(@Param("fingerprint") String fingerprint, @Param("sourceKey") String sourceKey,
                      @Param("sourceName") String sourceName, @Param("totalCases") int totalCases,
                      @Param("createdBy") String createdBy);

    AdminImports.Batch lockByFingerprint(@Param("fingerprint") String fingerprint);

    List<AdminImports.Batch> listBatches(@Param("limit") int limit, @Param("offset") long offset);

    List<AdminImports.Batch> listBatchesBefore(@Param("before") long before, @Param("limit") int limit);
}
