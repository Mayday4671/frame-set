package com.mayday.frameset.admin;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 后台字典聚合统计、模糊检索与并发共享锁查询 Mapper，SQL 位于 AdminDictionaryMapper.xml。
 */
@Mapper
interface AdminDictionaryMapper {

    Summary summary(@Param("section") String section);

    List<AdminDictionaries.Option> options(@Param("section") String section, @Param("limit") Integer limit,
                                          @Param("offset") long offset);

    List<AdminCases.Dictionary> searchCaseTags(@Param("query") String query);

    void insertSourceIgnore(@Param("slug") String slug, @Param("name") String name);

    void insertCategoryIgnore(@Param("slug") String slug, @Param("name") String name);

    void insertModelIgnore(@Param("slug") String slug, @Param("name") String name);

    void insertTagIgnore(@Param("slug") String slug, @Param("name") String name);

    CategoryLock findCategoryForShare(@Param("slug") String slug);

    SourceLock findSourceForShare(@Param("slug") String slug);

    String findEditableSourceForShare(@Param("slug") String slug);

    /** 字典项使用情况的查询摘要。 */
    record Summary(long total, int maxSortOrder) {}

    /** 变更分类前锁定的记录。 */
    record CategoryLock(long id, boolean enabled) {}

    /** 变更来源前锁定的记录。 */
    record SourceLock(String name, boolean enabled) {}
}
