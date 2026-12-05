package com.mayday.frameset.catalog;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.mayday.frameset.LocalTestMode;

import static com.mayday.frameset.catalog.CatalogModels.*;

@Service
@Transactional(readOnly = true)
class CatalogService {

    private final CatalogMapper mapper;
    private final boolean includeTest;

    CatalogService(CatalogMapper mapper, LocalTestMode testMode) {
        this.mapper = mapper;
        this.includeTest = testMode.enabled();
    }

    GalleryPage browse(Filter filter, String cursor, int limit) {
        var anchor = cursor == null ? null : mapper.findAnchor(cursor, includeTest);
        if (cursor != null && anchor == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "浏览位置已失效，请刷新列表");
        }

        var rows = mapper.findCards(filter, anchor, limit + 1, includeTest);
        var visible = rows.subList(0, Math.min(rows.size(), limit));
        var next = rows.size() > limit ? visible.getLast().slug() : null;
        return new GalleryPage(visible.stream().map(CardRow::toCard).toList(), next);
    }

    Facets facets() {
        return new Facets(mapper.findCategories(includeTest), mapper.findModels(includeTest), mapper.findTags(includeTest));
    }

    List<Card> saved(List<String> slugs) {
        return slugs.isEmpty() ? List.of() : mapper.findSavedCards(slugs, includeTest).stream().map(CardRow::toCard).toList();
    }

    Detail detail(String slug) {
        var card = requirePublishedCard(slug);
        var detail = mapper.findDetail(card.id());
        var source = new Source(detail.sourceName(), detail.sourceUrl(), detail.authorName());
        var images = mapper.findImages(card.id()).stream().map(image -> image.toImage(slug)).toList();
        return new Detail(card.toCard(), images, mapper.findCaseTags(card.id()), source, card.publishedAt());
    }

    List<Card> related(String slug) {
        var card = requirePublishedCard(slug);
        return mapper.findRelated(card.id(), card.categorySlug(), includeTest).stream().map(CardRow::toCard).toList();
    }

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
