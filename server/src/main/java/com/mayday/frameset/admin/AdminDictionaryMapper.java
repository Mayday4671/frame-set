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

    record Summary(long total, int maxSortOrder) {}

    record CategoryLock(long id, boolean enabled) {}

    record SourceLock(String name, boolean enabled) {}
}
