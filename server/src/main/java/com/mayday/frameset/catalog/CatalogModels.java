package com.mayday.frameset.catalog;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 公开图库与纯提示词接口的响应 DTO 及内部数据库行投影定义。
 */
final class CatalogModels {

    private CatalogModels() {
    }

    /** 通用筛选项（分类或模型） */
    record Facet(String slug, String name) {
    }

    /** 带关联作品数的标签筛选项 */
    record TagFacet(String slug, String name, long caseCount) {
    }

    /** 前台筛选面板聚合数据 */
    record Facets(List<Facet> categories, List<Facet> models, List<TagFacet> tags) {
    }

    /** 图片元数据与访问地址 */
    record Cover(int position, String url, int width, int height, String alt) {
    }

    /** 图库瀑布流卡片摘要 */
    record Card(String slug, String title, Facet category, Facet model, Cover cover, boolean demo) {
    }

    /** 图库游标分页响应 */
    record GalleryPage(List<Card> items, String nextCursor) {
    }

    /** 提示词原文、语种与中文译文 */
    record Prompt(String original, String language, String chinese) {
    }

    /** 详情页单张示例图及其对应提示词 */
    record Image(Cover media, Prompt prompt) {
    }

    /** 作品来源与作者署名信息 */
    record Source(String name, String url, String author) {
    }

    /** 纯提示词列表卡片（含截断后的预览正文） */
    record PromptCard(String slug, String title, String category, String author, String preview) {}

    /** 纯提示词游标分页响应 */
    record PromptPage(List<PromptCard> items, String nextCursor) {}

    /** 纯提示词页码分页响应 */
    record NumberedPromptPage(List<PromptCard> items, int page, long total) {}

    /** 纯提示词详情响应 */
    record PromptDetail(String title, String category, String model, Prompt prompt, Source source, List<Facet> tags) {}

    /** 纯提示词详情数据库行映射 */
    record PromptRow(long id, String title, String category, String model, String originalPrompt,
                     String originalLanguage, String chinesePrompt, String sourceName, String sourceUrl, String author) {
        PromptDetail toDetail(List<Facet> tags) {
            return new PromptDetail(title, category, model, new Prompt(originalPrompt, originalLanguage, chinesePrompt),
                    new Source(sourceName, sourceUrl, author), tags);
        }
    }

    /** 图文案例详情响应 */
    record Detail(Card summary, List<Image> images, List<Facet> tags, Source source,
                  LocalDateTime publishedAt) {
    }

    /** 图库列表查询过滤条件 */
    record Filter(String q, String category, List<String> models, List<String> tags, boolean popular) {
    }

    /** 游标翻页锚点，用于复合排序键稳定分页 */
    record Anchor(long id, LocalDateTime publishedAt, int popularity) {
    }

    /** 卡片查询行映射，转换为对外 {@link Card} */
    record CardRow(long id, String slug, String title, String categorySlug, String categoryName,
                   String modelSlug, String modelName, int width, int height, String altText,
                   LocalDateTime publishedAt, boolean demo) {
        Card toCard() {
            var model = modelSlug == null ? null : new Facet(modelSlug, modelName);
            var cover = new Cover(1, mediaUrl(slug, 1), width, height, altText);
            return new Card(slug, title, new Facet(categorySlug, categoryName), model, cover, demo);
        }
    }

    /** 案例详情来源字段行映射 */
    record DetailRow(String sourceName, String sourceUrl, String authorName) {
    }

    /** 案例媒体与提示词行映射 */
    record ImageRow(int position, int width, int height, String altText, String originalPrompt,
                    String originalLanguage, String chinesePrompt) {
        Image toImage(String slug) {
            var media = new Cover(position, mediaUrl(slug, position), width, height, altText);
            return new Image(media, new Prompt(originalPrompt, originalLanguage, chinesePrompt));
        }
    }

    /** 媒体读取所需的存储定位信息 */
    record StoredImage(String storageKey, String mimeType, String remoteUrl, boolean demo) {
    }

    private static String mediaUrl(String slug, int position) {
        return "/api/v1/media/" + slug + "/" + position;
    }
}
