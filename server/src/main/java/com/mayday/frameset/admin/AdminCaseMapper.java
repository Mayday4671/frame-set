package com.mayday.frameset.admin;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 后台案例与纯提示词复杂查询、并发锁及批量流转 Mapper，SQL 统一维护在 AdminCaseMapper.xml。
 */
@Mapper
interface AdminCaseMapper {

    List<AdminCases.Summary> listSummaries(@Param("status") String status, @Param("before") long before,
                                           @Param("promptOnly") Boolean promptOnly, @Param("limit") int limit);

    long countCases(@Param("status") String status, @Param("category") String category,
                    @Param("source") String source, @Param("sourceKey") String sourceKey,
                    @Param("term") String term, @Param("promptOnly") Boolean promptOnly);

    List<AdminCases.CaseRow> pageCases(@Param("status") String status, @Param("category") String category,
                                       @Param("source") String source, @Param("sourceKey") String sourceKey,
                                       @Param("term") String term, @Param("promptOnly") Boolean promptOnly,
                                       @Param("limit") int limit, @Param("offset") long offset);

    List<ExportRow> exportCasesChunk(@Param("status") String status, @Param("category") String category,
                                     @Param("source") String source, @Param("sourceKey") String sourceKey,
                                     @Param("term") String term, @Param("promptOnly") Boolean promptOnly,
                                     @Param("ids") List<Long> ids, @Param("before") long before,
                                     @Param("limit") int limit);

    List<AdminCases.StatusCount> countStatuses(@Param("promptOnly") Boolean promptOnly);

    List<AdminCases.SourceCount> countSources(@Param("promptOnly") Boolean promptOnly);

    AdminCases.Entry findDetailEntry(@Param("id") long id);

    List<AdminCases.Dictionary> findCaseTags(@Param("id") long id);

    List<AdminCases.Review> findReviewHistory(@Param("id") long id);

    List<AdminCases.StoredImage> findStoredImages(@Param("id") long id);

    void insertNewCase(@Param("slug") String slug, @Param("title") String title,
                       @Param("categoryId") long categoryId, @Param("modelId") Long modelId,
                       @Param("sourceName") String sourceName, @Param("sourceUrl") String sourceUrl,
                       @Param("sourceKey") String sourceKey, @Param("externalId") String externalId,
                       @Param("authorName") String authorName, @Param("originalPrompt") String originalPrompt,
                       @Param("originalLanguage") String originalLanguage, @Param("chinesePrompt") String chinesePrompt,
                       @Param("rightsLicense") String rightsLicense, @Param("rightsEvidenceUrl") String rightsEvidenceUrl,
                       @Param("promptOnly") boolean promptOnly);

    AdminCases.SavedCase lockManualCase(@Param("slug") String slug, @Param("sourceKey") String sourceKey,
                                        @Param("externalId") String externalId, @Param("promptOnly") boolean promptOnly);

    void insertImportedCaseIgnore(@Param("slug") String slug, @Param("title") String title,
                                  @Param("categoryId") long categoryId, @Param("modelId") Long modelId,
                                  @Param("sourceName") String sourceName, @Param("sourceUrl") String sourceUrl,
                                  @Param("sourceKey") String sourceKey, @Param("externalId") String externalId,
                                  @Param("authorName") String authorName, @Param("originalPrompt") String originalPrompt,
                                  @Param("originalLanguage") String originalLanguage, @Param("chinesePrompt") String chinesePrompt,
                                  @Param("status") String status, @Param("rightsLicense") String rightsLicense,
                                  @Param("rightsEvidenceUrl") String rightsEvidenceUrl, @Param("importBatchId") long importBatchId);

    List<String> findExistingExternalIds(@Param("sourceKey") String sourceKey,
                                         @Param("externalIds") List<String> externalIds);

    AdminImports.ImportedCase lockImportedCase(@Param("sourceKey") String sourceKey, @Param("externalId") String externalId);

    void insertCaseTagsIgnore(@Param("caseId") long caseId, @Param("tagSlugs") List<String> tagSlugs);

    List<Long> lockIdsForDelete(@Param("ids") List<Long> ids);

    AdminCases.EditTarget lockForEdit(@Param("id") long id);

    List<AdminCases.ReviewTarget> lockForReview(@Param("ids") List<Long> ids);

    int updateReviewStatus(@Param("ids") List<Long> ids, @Param("status") String status);

    void insertReviewRecords(@Param("ids") List<Long> ids, @Param("action") String action,
                             @Param("note") String note, @Param("username") String username);

    /** 案例导出所需的扁平查询结果。 */
    record ExportRow(long id, String slug, String title, String category, String modelName, String sourceName,
                     String sourceUrl, String authorName, String status, String originalLanguage,
                     String originalPrompt, String chinesePrompt, LocalDateTime collectedAt) {}
}
