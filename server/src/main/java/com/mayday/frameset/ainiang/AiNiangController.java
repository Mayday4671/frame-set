package com.mayday.frameset.ainiang;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 「AI 娘化」专题公开查询接口（返回已发布的角色档案、多图设定及二创作品合集）。
 */
@RestController
@RequestMapping("/api/v1/ai-niang")
class AiNiangController {

    private static final CacheControl PUBLIC_CACHE = CacheControl.maxAge(Duration.ofSeconds(60))
            .cachePublic().staleWhileRevalidate(Duration.ofSeconds(120));

    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<OriginLink>> ORIGIN_LINK_LIST_TYPE = new TypeReference<>() {};

    private final AiNiangCharacterMapper characterMapper;
    private final AiNiangImageMapper imageMapper;
    private final AiNiangFanworkMapper fanworkMapper;
    private final ObjectMapper objectMapper;

    AiNiangController(
            AiNiangCharacterMapper characterMapper,
            AiNiangImageMapper imageMapper,
            AiNiangFanworkMapper fanworkMapper,
            ObjectMapper objectMapper) {
        this.characterMapper = characterMapper;
        this.imageMapper = imageMapper;
        this.fanworkMapper = fanworkMapper;
        this.objectMapper = objectMapper;
    }

    /**
     * 获取 AI 娘化专题完整公开数据（角色档案 + 关联人像库 ID + 图片列表 + 二创合集统计与列表）。
     */
    @GetMapping
    @Transactional(readOnly = true)
    ResponseEntity<AiNiangCatalog> catalog() {
        List<AiNiangCharacterEntity> chars = characterMapper.selectList(
                new LambdaQueryWrapper<AiNiangCharacterEntity>()
                        .eq(AiNiangCharacterEntity::getPublished, true)
                        .orderByAsc(AiNiangCharacterEntity::getSortOrder, AiNiangCharacterEntity::getId));

        List<AiNiangImageEntity> images = chars.isEmpty()
                ? List.of()
                : imageMapper.selectList(
                        new LambdaQueryWrapper<AiNiangImageEntity>()
                                .in(AiNiangImageEntity::getCharacterId, chars.stream().map(AiNiangCharacterEntity::getId).toList())
                                .orderByAsc(AiNiangImageEntity::getSortOrder, AiNiangImageEntity::getId));

        Map<Long, List<CharacterImage>> imagesByChar = new LinkedHashMap<>();
        for (AiNiangImageEntity img : images) {
            imagesByChar.computeIfAbsent(img.getCharacterId(), ignored -> new ArrayList<>())
                    .add(new CharacterImage(
                            img.getId(),
                            img.getVariant(),
                            img.getTitle(),
                            img.getUrl(),
                            img.getAlt(),
                            img.getAuthor(),
                            img.getLicense(),
                            img.getSourceUrl(),
                            img.getWidth(),
                            img.getHeight()));
        }

        List<CharacterView> characterViews = chars.stream()
                .map(c -> new CharacterView(
                        c.getId(),
                        c.getSlug(),
                        c.getName(),
                        c.getTagline() == null ? "" : c.getTagline(),
                        c.getModelName() == null ? "" : c.getModelName(),
                        c.getModelVendor(),
                        readJson(c.getAliasesJson(), STRING_LIST_TYPE),
                        c.getIntro() == null ? "" : c.getIntro(),
                        c.getNote() == null ? "" : c.getNote(),
                        readJson(c.getAppearanceFeaturesJson(), STRING_LIST_TYPE),
                        c.getCreator(),
                        c.getCreatorLicense(),
                        c.getProfileUrl(),
                        readJson(c.getOriginLinksJson(), ORIGIN_LINK_LIST_TYPE),
                        c.getRefItemId(),
                        List.copyOf(imagesByChar.getOrDefault(c.getId(), List.of()))))
                .toList();

        List<AiNiangFanworkEntity> works = fanworkMapper.selectList(
                new LambdaQueryWrapper<AiNiangFanworkEntity>()
                        .eq(AiNiangFanworkEntity::getPublished, true)
                        .orderByAsc(AiNiangFanworkEntity::getSortOrder, AiNiangFanworkEntity::getId));

        Map<String, Integer> collectionCounts = new LinkedHashMap<>();
        List<FanworkView> fanworkViews = works.stream().map(w -> {
            String coll = (w.getCollectionName() == null || w.getCollectionName().isBlank()) ? null : w.getCollectionName();
            String bucket = coll == null ? "独立作品" : coll;
            collectionCounts.merge(bucket, 1, Integer::sum);
            return new FanworkView(
                    w.getId(),
                    w.getTitle(),
                    w.getAuthor(),
                    w.getPlatform(),
                    w.getPublishedDate(),
                    w.getUrl(),
                    coll);
        }).toList();

        List<CollectionCount> collections = collectionCounts.entrySet().stream()
                .map(e -> new CollectionCount(e.getKey(), e.getValue()))
                .toList();

        return ResponseEntity.ok()
                .cacheControl(PUBLIC_CACHE)
                .body(new AiNiangCatalog(
                        characterViews.size(),
                        images.size(),
                        fanworkViews.size(),
                        collections,
                        characterViews,
                        fanworkViews));
    }

    private <T> List<T> readJson(String raw, TypeReference<List<T>> type) {
        if (raw == null || raw.isBlank()) return List.of();
        try {
            List<T> parsed = objectMapper.readValue(raw, type);
            return parsed == null ? List.of() : List.copyOf(parsed);
        } catch (Exception ignored) {
            return List.of();
        }
    }

    /** 角色相关的来源链接。 */
    record OriginLink(String label, String url) {}

    /** 角色展示图与图片说明。 */
    record CharacterImage(
            Long id,
            String variant,
            String title,
            String url,
            String alt,
            String author,
            String license,
            String sourceUrl,
            Integer width,
            Integer height) {}

    /** 角色档案及其关联图片。 */
    record CharacterView(
            Long id,
            String slug,
            String name,
            String tagline,
            String model,
            String modelVendor,
            List<String> aliases,
            String intro,
            String note,
            List<String> appearanceFeatures,
            String creator,
            String creatorLicense,
            String profileUrl,
            List<OriginLink> originLinks,
            Long refItemId,
            List<CharacterImage> images) {}

    /** 二创作品的展示信息。 */
    record FanworkView(
            Long id,
            String title,
            String author,
            String platform,
            String date,
            String url,
            String collection) {}

    /** 专题集合的数量统计。 */
    record CollectionCount(String name, int count) {}

    /** 前台专题所需的角色、二创作品与统计信息。 */
    record AiNiangCatalog(
            int characterCount,
            int imageCount,
            int fanworkCount,
            List<CollectionCount> collections,
            List<CharacterView> characters,
            List<FanworkView> fanworks) {}
}
