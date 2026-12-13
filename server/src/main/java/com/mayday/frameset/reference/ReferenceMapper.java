package com.mayday.frameset.reference;

import java.util.List;

import com.mayday.frameset.entity.ReferenceItemEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 参考图库复杂查询、聚合计数、幂等导入与参考字典统计 Mapper，SQL 统一维护在 ReferenceMapper.xml。
 */
@Mapper
interface ReferenceMapper {

    long countBrowse(@Param("filter") References.Browse filter, @Param("q") String q,
                     @Param("facetGroups") List<FacetGroup> facetGroups);

    List<References.Row> pageBrowse(@Param("filter") References.Browse filter, @Param("q") String q,
                                    @Param("facetGroups") List<FacetGroup> facetGroups,
                                    @Param("limit") int limit, @Param("offset") long offset);

    List<References.Row> exportChunk(@Param("filter") References.Browse filter, @Param("q") String q,
                                     @Param("facetGroups") List<FacetGroup> facetGroups,
                                     @Param("ids") List<Long> ids, @Param("before") long before,
                                     @Param("limit") int limit);

    List<References.FacetCount> findFacetCounts(@Param("library") String library,
                                                @Param("includeSensitive") boolean includeSensitive,
                                                @Param("publicOnly") boolean publicOnly);

    List<References.SourceCount> findSourceCounts(@Param("library") String library,
                                                  @Param("includeSensitive") boolean includeSensitive,
                                                  @Param("publicOnly") boolean publicOnly);

    List<References.LibraryCount> findLibraryCounts(@Param("includeSensitive") boolean includeSensitive);

    References.Row findRandomRow(@Param("library") String library, @Param("includeSensitive") boolean includeSensitive,
                                 @Param("offset") long offset);

    References.Row findRow(@Param("id") long id, @Param("publicOnly") boolean publicOnly,
                           @Param("safe") boolean safe, @Param("lock") boolean lock);

    List<References.Row> findPublishedByIds(@Param("ids") List<Long> ids, @Param("safe") boolean safe);

    void upsertItem(@Param("item") ReferenceItemEntity item);

    Long lockItemId(@Param("library") String library, @Param("sourceKey") String sourceKey,
                    @Param("externalId") String externalId);

    void insertFacetIgnore(@Param("library") String library, @Param("groupKey") String groupKey,
                           @Param("valueKey") String valueKey, @Param("label") String label);

    void insertItemFacet(@Param("itemId") long itemId, @Param("library") String library,
                         @Param("groupKey") String groupKey, @Param("valueKey") String valueKey);

    void markSensitivePoseIfNeeded(@Param("id") long id);

    List<ItemFacetRow> findItemFacets(@Param("ids") List<Long> ids);

    List<AdminReferenceDictionaryController.Option> listDictionaryOptions(@Param("library") String library,
                                                                          @Param("group") String group);

    /** 同一筛选组内可匹配的选项编码。 */
    record FacetGroup(String group, List<String> values) {}

    /** 参考素材与筛选项的关联投影。 */
    record ItemFacetRow(long itemId, String groupKey, String valueKey, String label) {}
}
