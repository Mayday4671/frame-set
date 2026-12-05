package com.mayday.frameset.catalog;

import java.time.LocalDateTime;
import java.util.List;

final class CatalogModels {

    private CatalogModels() {
    }

    record Facet(String slug, String name) {
    }

    record TagFacet(String slug, String name, long caseCount) {
    }

    record Facets(List<Facet> categories, List<Facet> models, List<TagFacet> tags) {
    }

    record Cover(int position, String url, int width, int height, String alt) {
    }

    record Card(String slug, String title, Facet category, Facet model, Cover cover, boolean demo) {
    }

    record GalleryPage(List<Card> items, String nextCursor) {
    }

    record Prompt(String original, String language, String chinese) {
    }

    record Image(Cover media, Prompt prompt) {
    }

    record Source(String name, String url, String author) {
    }

    record Detail(Card summary, List<Image> images, List<Facet> tags, Source source,
                  LocalDateTime publishedAt) {
    }

    record Filter(String q, String category, List<String> models, List<String> tags, boolean popular) {
    }

    record Anchor(long id, LocalDateTime publishedAt, int popularity) {
    }

    record CardRow(long id, String slug, String title, String categorySlug, String categoryName,
                   String modelSlug, String modelName, int width, int height, String altText,
                   LocalDateTime publishedAt, boolean demo) {
        Card toCard() {
            var model = modelSlug == null ? null : new Facet(modelSlug, modelName);
            var cover = new Cover(1, mediaUrl(slug, 1), width, height, altText);
            return new Card(slug, title, new Facet(categorySlug, categoryName), model, cover, demo);
        }
    }

    record DetailRow(String sourceName, String sourceUrl, String authorName) {
    }

    record ImageRow(int position, int width, int height, String altText, String originalPrompt,
                    String originalLanguage, String chinesePrompt) {
        Image toImage(String slug) {
            var media = new Cover(position, mediaUrl(slug, position), width, height, altText);
            return new Image(media, new Prompt(originalPrompt, originalLanguage, chinesePrompt));
        }
    }

    record StoredImage(String storageKey, String mimeType, String remoteUrl, boolean demo) {
    }

    private static String mediaUrl(String slug, int position) {
        return "/api/v1/media/" + slug + "/" + position;
    }
}
