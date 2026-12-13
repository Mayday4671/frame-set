package com.mayday.frameset.catalog;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mayday.frameset.entity.PromptCaseEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import static com.mayday.frameset.catalog.CatalogModels.Anchor;
import static com.mayday.frameset.catalog.CatalogModels.CardRow;
import static com.mayday.frameset.catalog.CatalogModels.DetailRow;
import static com.mayday.frameset.catalog.CatalogModels.Facet;
import static com.mayday.frameset.catalog.CatalogModels.Filter;
import static com.mayday.frameset.catalog.CatalogModels.ImageRow;
import static com.mayday.frameset.catalog.CatalogModels.PromptCard;
import static com.mayday.frameset.catalog.CatalogModels.PromptRow;
import static com.mayday.frameset.catalog.CatalogModels.StoredImage;
import static com.mayday.frameset.catalog.CatalogModels.TagFacet;

/**
 * 公开图库与纯提示词只读查询 Mapper，对应 CatalogMapper.xml。
 */
@Mapper
interface CatalogMapper extends BaseMapper<PromptCaseEntity> {

    List<CardRow> findCards(@Param("filter") Filter filter, @Param("anchor") Anchor anchor,
                            @Param("limit") int limit);

    Anchor findAnchor(@Param("slug") String slug, @Param("promptOnly") boolean promptOnly);

    List<PromptCard> findPromptCards(@Param("q") String q, @Param("anchor") Anchor anchor,
                                     @Param("limit") int limit, @Param("offset") long offset);

    long countPromptCards(@Param("q") String q);

    PromptRow findPrompt(@Param("slug") String slug);

    CardRow findCard(@Param("slug") String slug);

    List<CardRow> findSavedCards(@Param("slugs") List<String> slugs);

    DetailRow findDetail(@Param("id") long id);

    List<ImageRow> findImages(@Param("id") long id);

    List<Facet> findCaseTags(@Param("id") long id);

    List<CardRow> findRelated(@Param("id") long id, @Param("category") String category);

    List<Facet> findCategories();

    List<Facet> findModels();

    List<TagFacet> findTags(@Param("minCases") int minCases, @Param("limit") Integer limit,
                            @Param("slugs") List<String> slugs);

    StoredImage findMedia(@Param("slug") String slug, @Param("position") int position);

    int insertFeedback(@Param("slug") String slug, @Param("kind") String kind,
                       @Param("message") String message);
}
