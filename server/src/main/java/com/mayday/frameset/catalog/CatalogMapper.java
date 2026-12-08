package com.mayday.frameset.catalog;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mayday.frameset.entity.PromptCaseEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import static com.mayday.frameset.catalog.CatalogModels.*;

/**
 * 公开图库与纯提示词只读查询 Mapper，对应 CatalogMapper.xml。
 */
@Mapper
interface CatalogMapper extends BaseMapper<PromptCaseEntity> {

    List<CardRow> findCards(@Param("filter") Filter filter, @Param("anchor") Anchor anchor,
                            @Param("limit") int limit, @Param("includeTest") boolean includeTest);

    Anchor findAnchor(@Param("slug") String slug, @Param("includeTest") boolean includeTest,
                      @Param("promptOnly") boolean promptOnly);

    List<PromptCard> findPromptCards(@Param("q") String q, @Param("anchor") Anchor anchor,
                                     @Param("limit") int limit, @Param("offset") long offset,
                                     @Param("includeTest") boolean includeTest);

    long countPromptCards(@Param("q") String q, @Param("includeTest") boolean includeTest);

    PromptRow findPrompt(@Param("slug") String slug, @Param("includeTest") boolean includeTest);

    CardRow findCard(@Param("slug") String slug, @Param("includeTest") boolean includeTest);

    List<CardRow> findSavedCards(@Param("slugs") List<String> slugs, @Param("includeTest") boolean includeTest);

    DetailRow findDetail(@Param("id") long id);

    List<ImageRow> findImages(@Param("id") long id);

    List<Facet> findCaseTags(@Param("id") long id);

    List<CardRow> findRelated(@Param("id") long id, @Param("category") String category,
                              @Param("includeTest") boolean includeTest);

    List<Facet> findCategories(@Param("includeTest") boolean includeTest);

    List<Facet> findModels(@Param("includeTest") boolean includeTest);

    List<TagFacet> findTags(@Param("includeTest") boolean includeTest);

    StoredImage findMedia(@Param("slug") String slug, @Param("position") int position,
                         @Param("includeTest") boolean includeTest);

    int insertFeedback(@Param("slug") String slug, @Param("kind") String kind,
                       @Param("message") String message, @Param("includeTest") boolean includeTest);
}
