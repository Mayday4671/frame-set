package com.mayday.frameset.catalog;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.mayday.frameset.LocalTestMode;

import static com.mayday.frameset.catalog.CatalogModels.*;

/**
 * 公开图库与纯提示词只读查询服务。
 * <p>所有查询强制过滤已发布状态，仅在本地测试模式（{@link LocalTestMode}）下放行 {@code test_only} 案例。</p>
 */
@Service
@Transactional(readOnly = true)
class CatalogService {

    private final CatalogMapper mapper;
    private final boolean includeTest;

    CatalogService(CatalogMapper mapper, LocalTestMode testMode) {
        this.mapper = mapper;
        this.includeTest = testMode.enabled();
    }

    /**
     * 游标分页浏览图文案例，通过多查 1 条（{@code limit + 1}）判断是否存在下一页。
     */
    GalleryPage browse(Filter filter, String cursor, int limit) {
        var anchor = anchor(cursor, false);
        var rows = mapper.findCards(filter, anchor, limit + 1, includeTest);
        var visible = rows.subList(0, Math.min(rows.size(), limit));
        var next = rows.size() > limit ? visible.getLast().slug() : null;
        return new GalleryPage(visible.stream().map(CardRow::toCard).toList(), next);
    }

    /**
     * 游标分页浏览纯提示词列表。
     */
    PromptPage browsePrompts(String q, String cursor, int limit) {
        var rows = mapper.findPromptCards(q, anchor(cursor, true), limit + 1, 0, includeTest);
        var visible = rows.subList(0, Math.min(rows.size(), limit));
        return new PromptPage(visible, rows.size() > limit ? visible.getLast().slug() : null);
    }

    /**
     * 页码分页浏览纯提示词列表，超出最大页码时自动钳制到最后一页。
     */
    NumberedPromptPage pagePrompts(String q, int requestedPage, int limit) {
        long total = mapper.countPromptCards(q, includeTest);
        int page = (int) Math.min(requestedPage, Math.max(1, Math.ceilDiv(total, limit)));
        long offset = (page - 1L) * limit;
        var rows = total == 0 ? List.<PromptCard>of() : mapper.findPromptCards(q, null, limit, offset, includeTest);
        return new NumberedPromptPage(rows, page, total);
    }

    /**
     * 按 slug 查询纯提示词详情及其关联标签。
     */
    PromptDetail prompt(String slug) {
        var row = mapper.findPrompt(slug, includeTest);
        if (row == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "提示词不存在");
        return row.toDetail(mapper.findCaseTags(row.id()));
    }

    /**
     * 将游标 slug 解析为排序锚点（发布时间、热度、主键），用于复合键稳定翻页。
     */
    private Anchor anchor(String cursor, boolean promptOnly) {
        if (cursor == null) return null;
        var anchor = mapper.findAnchor(cursor, includeTest, promptOnly);
        if (anchor == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "浏览位置已失效，请刷新列表");
        return anchor;
    }

    /**
     * 汇总公开图库的分类、模型与标签筛选项。
     */
    Facets facets() {
        return new Facets(mapper.findCategories(includeTest), mapper.findModels(includeTest), mapper.findTags(includeTest));
    }

    /**
     * 按收藏 slug 列表查询仍公开可见的作品卡片。
     */
    List<Card> saved(List<String> slugs) {
        return slugs.isEmpty() ? List.of() : mapper.findSavedCards(slugs, includeTest).stream().map(CardRow::toCard).toList();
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
        return mapper.findRelated(card.id(), card.categorySlug(), includeTest).stream().map(CardRow::toCard).toList();
    }

    /**
     * 定位已发布案例指定位置的图片存储元数据，未发布作品不可被匿名访问。
     */
    StoredImage media(String slug, int position) {
        var image = mapper.findMedia(slug, position, includeTest);
        if (image == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "图片不存在");
        }
        return image;
    }

    private CardRow requirePublishedCard(String slug) {
        var card = mapper.findCard(slug, includeTest);
        if (card == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "案例不存在");
        }
        return card;
    }
}
