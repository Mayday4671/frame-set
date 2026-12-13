package com.mayday.frameset.catalog;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static com.mayday.frameset.catalog.CatalogModels.Anchor;
import static com.mayday.frameset.catalog.CatalogModels.Card;
import static com.mayday.frameset.catalog.CatalogModels.CardRow;
import static com.mayday.frameset.catalog.CatalogModels.Detail;
import static com.mayday.frameset.catalog.CatalogModels.Facet;
import static com.mayday.frameset.catalog.CatalogModels.Facets;
import static com.mayday.frameset.catalog.CatalogModels.Filter;
import static com.mayday.frameset.catalog.CatalogModels.GalleryPage;
import static com.mayday.frameset.catalog.CatalogModels.NumberedPromptPage;
import static com.mayday.frameset.catalog.CatalogModels.PromptCard;
import static com.mayday.frameset.catalog.CatalogModels.PromptDetail;
import static com.mayday.frameset.catalog.CatalogModels.PromptPage;
import static com.mayday.frameset.catalog.CatalogModels.Source;
import static com.mayday.frameset.catalog.CatalogModels.StoredImage;
import static com.mayday.frameset.catalog.CatalogModels.TagFacet;

/**
 * 公开图库与纯提示词只读查询服务。
 * <p>所有查询均按正式状态规则强制过滤已发布（{@code PUBLISHED}）作品。</p>
 */
@Service
@Transactional(readOnly = true)
class CatalogService {

    private final CatalogMapper mapper;

    CatalogService(CatalogMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * 游标分页浏览图文案例，通过多查 1 条（{@code limit + 1}）判断是否存在下一页。
     */
    GalleryPage browse(Filter filter, String cursor, int limit) {
        var anchor = anchor(cursor, false);
        var rows = mapper.findCards(filter, anchor, limit + 1);
        var visible = rows.subList(0, Math.min(rows.size(), limit));
        var next = rows.size() > limit ? visible.getLast().slug() : null;
        return new GalleryPage(visible.stream().map(CardRow::toCard).toList(), next);
    }

    /**
     * 游标分页浏览纯提示词列表。
     */
    PromptPage browsePrompts(String q, String cursor, int limit) {
        var rows = mapper.findPromptCards(q, anchor(cursor, true), limit + 1, 0);
        var visible = rows.subList(0, Math.min(rows.size(), limit));
        return new PromptPage(visible, rows.size() > limit ? visible.getLast().slug() : null);
    }

    /**
     * 页码分页浏览纯提示词列表，超出最大页码时自动钳制到最后一页。
     */
    NumberedPromptPage pagePrompts(String q, int requestedPage, int limit) {
        long total = mapper.countPromptCards(q);
        int page = (int) Math.min(requestedPage, Math.max(1, Math.ceilDiv(total, limit)));
        long offset = (page - 1L) * limit;
        var rows = total == 0 ? List.<PromptCard>of() : mapper.findPromptCards(q, null, limit, offset);
        return new NumberedPromptPage(rows, page, total);
    }

    /**
     * 按 slug 查询纯提示词详情及其关联标签。
     */
    PromptDetail prompt(String slug) {
        var row = mapper.findPrompt(slug);
        if (row == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "提示词不存在");
        return row.toDetail(mapper.findCaseTags(row.id()));
    }

    /**
     * 将游标 slug 解析为排序锚点（发布时间、热度、主键），用于复合键稳定翻页。
     */
    private Anchor anchor(String cursor, boolean promptOnly) {
        if (cursor == null) return null;
        var anchor = mapper.findAnchor(cursor, promptOnly);
        if (anchor == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "浏览位置已失效，请刷新列表");
        return anchor;
    }

    /**
     * 汇总公开图库的分类、模型与标签筛选项。
     */
    Facets facets(boolean compact, List<String> selected) {
        if (!compact) return new Facets(mapper.findCategories(), mapper.findModels(), tags(1));
        // 折叠时展示前 8 个，多取一个用于判断是否显示「更多标签」。
        var tags = new ArrayList<>(mapper.findTags(10, 9, List.of()));
        var missing = selected.stream().filter(slug -> tags.stream().noneMatch(tag -> tag.slug().equals(slug))).toList();
        if (!missing.isEmpty()) tags.addAll(mapper.findTags(1, null, missing));
        return new Facets(mapper.findCategories(), mapper.findModels(), tags);
    }

    /** 查询公开可用分类列表（独立单表聚合，避免重复查询模型与标签） */
    List<Facet> categories() {
        return mapper.findCategories();
    }

    /** 查询公开可用模型列表（独立单表聚合） */
    List<Facet> models() {
        return mapper.findModels();
    }

    /** 查询公开可用标签列表及关联案例数（独立单表聚合） */
    List<TagFacet> tags(int minCases) {
        return mapper.findTags(minCases, null, List.of());
    }

    /**
     * 按收藏 slug 列表查询仍公开可见的作品卡片。
     */
    List<Card> saved(List<String> slugs) {
        return slugs.isEmpty() ? List.of() : mapper.findSavedCards(slugs).stream().map(CardRow::toCard).toList();
    }

    /**
     * 查询公开图文案例的完整详情（基本信息、组图及对应提示词、标签、来源）。
     */
    Detail detail(String slug) {
        var card = requirePublishedCard(slug);
        var detail = mapper.findDetail(card.id());
        var source = new Source(detail.sourceName(), detail.sourceUrl(), detail.authorName());
        var images = mapper.findImages(card.id()).stream().map(image -> image.toImage(slug)).toList();
        return new Detail(card.toCard(), images, mapper.findCaseTags(card.id()), source, card.publishedAt());
    }

    /**
     * 查询与当前案例同分类的相关公开作品。
     */
    List<Card> related(String slug) {
        var card = requirePublishedCard(slug);
        return mapper.findRelated(card.id(), card.categorySlug()).stream().map(CardRow::toCard).toList();
    }

    /**
     * 定位已发布案例指定位置的图片存储元数据，未发布作品不可被匿名访问。
     */
    StoredImage media(String slug, int position) {
        var image = mapper.findMedia(slug, position);
        if (image == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "图片不存在");
        }
        return image;
    }

    private CardRow requirePublishedCard(String slug) {
        var card = mapper.findCard(slug);
        if (card == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "案例不存在");
        }
        return card;
    }
}
