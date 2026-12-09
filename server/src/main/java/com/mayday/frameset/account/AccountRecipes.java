package com.mayday.frameset.account;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mayday.frameset.entity.SiteUserCharacterRecipeEntity;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * 用户角色合成组合与参考收藏批量合并事务服务。
 * <p>通过对目标用户行施加 {@code FOR UPDATE} 悲观锁并批量预查询引用素材图库归属，
 * 串行化单用户的组合创建与访客批量合并，彻底杜绝并发突破 100 组上限、重复写入与 N+1 查询。</p>
 */
@Service
class AccountRecipes {
    static final int MAX_RECIPES_PER_USER = 100;

    private final AccountMapper mapper;
    private final SiteUserCharacterRecipeMapper recipeMapper;

    AccountRecipes(AccountMapper mapper, SiteUserCharacterRecipeMapper recipeMapper) {
        this.mapper = mapper;
        this.recipeMapper = recipeMapper;
    }

    /**
     * 在单事务内按 itemId 去重后通过单条批量 Upsert SQL 合并访客本地参考素材收藏。
     */
    @Transactional
    void mergeReferenceFavorites(long ownerId, List<AccountController.ReferenceFavoriteEntry> entries) {
        if (entries == null || entries.isEmpty()) return;
        var deduped = new LinkedHashMap<Long, AccountMapper.ReferenceFavoriteInput>();
        for (var entry : entries) {
            deduped.putIfAbsent(entry.itemId(),
                    new AccountMapper.ReferenceFavoriteInput(entry.itemId(), sanitizeImageUrl(entry.imageUrl())));
        }
        if (!deduped.isEmpty()) {
            mapper.saveReferenceFavoritesBatch(ownerId, new ArrayList<>(deduped.values()));
        }
    }

    /**
     * 在用户行锁与事务保护下新增一条角色合成组合（单用户上限 100 组）。
     */
    @Transactional
    AccountMapper.RecipeRow create(long ownerId, AccountController.RecipeInput input) {
        if (mapper.lockUserForUpdate(ownerId) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "账号不存在");
        }
        long count = recipeMapper.selectCount(Wrappers.<SiteUserCharacterRecipeEntity>lambdaQuery()
                .eq(SiteUserCharacterRecipeEntity::getUserId, ownerId));
        if (count >= MAX_RECIPES_PER_USER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "最多只能保存 100 组角色组合，请先清理旧组合");
        }
        var libraries = loadPublishedLibraries(List.of(input));
        var entity = buildRecipeEntity(ownerId, input, libraries);
        if (entity == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请至少保留一项已发布的参考素材");
        }
        recipeMapper.insert(entity);
        var created = recipeMapper.selectById(entity.getId());
        return toRecipeRow(created == null ? entity : created);
    }

    /**
     * 在用户行锁与单事务保护下合并访客本地角色组合（单次批量校验槽位归属、按内容去重并严格受 100 组上限保护）。
     */
    @Transactional
    void merge(long ownerId, List<AccountController.RecipeInput> inputs) {
        if (inputs == null || inputs.isEmpty()) return;
        if (mapper.lockUserForUpdate(ownerId) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "账号不存在");
        }
        var existing = new ArrayList<>(mapper.listRecipes(ownerId));
        if (existing.size() >= MAX_RECIPES_PER_USER) return;
        var libraries = loadPublishedLibraries(inputs);
        for (var input : inputs) {
            if (existing.size() >= MAX_RECIPES_PER_USER) break;
            var entity = buildRecipeEntity(ownerId, input, libraries);
            if (entity == null) continue;
            boolean duplicate = existing.stream().anyMatch(row ->
                    Objects.equals(row.name(), entity.getName())
                            && Objects.equals(row.portraitItemId(), entity.getPortraitItemId())
                            && Objects.equals(row.costumeItemId(), entity.getCostumeItemId())
                            && Objects.equals(row.poseItemId(), entity.getPoseItemId())
                            && Objects.equals(row.styleKey(), entity.getStyleKey())
                            && Objects.equals(row.customPrompt(), entity.getCustomPrompt()));
            if (!duplicate) {
                recipeMapper.insert(entity);
                existing.add(toRecipeRow(entity));
            }
        }
    }

    /** 一次性批量查询所有涉及槽位 ID 的已发布图库归属映射，消除循环内 N+1 查询 */
    private Map<Long, String> loadPublishedLibraries(List<AccountController.RecipeInput> inputs) {
        var ids = new LinkedHashSet<Long>();
        for (var input : inputs) {
            if (input.portraitItemId() != null) ids.add(input.portraitItemId());
            if (input.costumeItemId() != null) ids.add(input.costumeItemId());
            if (input.poseItemId() != null) ids.add(input.poseItemId());
        }
        if (ids.isEmpty()) return Map.of();
        var map = new HashMap<Long, String>();
        for (var row : mapper.findPublishedReferenceLibraries(new ArrayList<>(ids))) {
            map.put(row.id(), row.library());
        }
        return map;
    }

    /** 校验三槽位参考素材的发布状态与图库归属并构造待入库组合实体；若全部槽位均无效则返回 {@code null} */
    private static SiteUserCharacterRecipeEntity buildRecipeEntity(
            long ownerId, AccountController.RecipeInput input, Map<Long, String> libraries) {
        Long portraitId = verifiedSlotId(input.portraitItemId(), "portrait", libraries);
        Long costumeId = verifiedSlotId(input.costumeItemId(), "costume", libraries);
        Long poseId = verifiedSlotId(input.poseItemId(), "pose", libraries);
        if (portraitId == null && costumeId == null && poseId == null) return null;
        var entity = new SiteUserCharacterRecipeEntity();
        entity.setUserId(ownerId);
        entity.setName(input.name().strip());
        entity.setPortraitItemId(portraitId);
        entity.setPortraitImageUrl(portraitId == null ? null : sanitizeImageUrl(input.portraitImageUrl()));
        entity.setCostumeItemId(costumeId);
        entity.setCostumeImageUrl(costumeId == null ? null : sanitizeImageUrl(input.costumeImageUrl()));
        entity.setPoseItemId(poseId);
        entity.setPoseImageUrl(poseId == null ? null : sanitizeImageUrl(input.poseImageUrl()));
        entity.setStyleKey(input.styleKey() == null || input.styleKey().isBlank() ? "realistic" : input.styleKey());
        entity.setCustomPrompt(blankToNull(input.customPrompt()));
        return entity;
    }

    /** 校验槽位参考素材是否已发布且属于预期图库，不满足时返回 {@code null} */
    private static Long verifiedSlotId(Long itemId, String expectedLibrary, Map<Long, String> libraries) {
        if (itemId == null) return null;
        return expectedLibrary.equals(libraries.get(itemId)) ? itemId : null;
    }

    /**
     * 清洗可选的参考图链接：仅放行不含控制字符的公网 HTTPS 地址或站内单斜杠相对路径，其余一律丢弃为 {@code null}。
     */
    static String sanitizeImageUrl(String value) {
        String trimmed = blankToNull(value);
        if (trimmed == null || trimmed.chars().anyMatch(ch -> Character.isISOControl(ch) || Character.isWhitespace(ch))) {
            return null;
        }
        if (trimmed.startsWith("/") && !trimmed.startsWith("//")) {
            return trimmed;
        }
        try {
            var uri = URI.create(trimmed);
            String host = uri.getHost();
            if (host != null && uri.getUserInfo() == null && "https".equalsIgnoreCase(uri.getScheme())
                    && !"localhost".equalsIgnoreCase(host) && !host.startsWith("127.") && !host.equals("::1")) {
                return trimmed;
            }
        } catch (IllegalArgumentException ignored) {
            // 非法 URL 格式统一忽略，回退由参考素材默认主图展示。
        }
        return null;
    }

    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static AccountMapper.RecipeRow toRecipeRow(SiteUserCharacterRecipeEntity entity) {
        LocalDateTime now = LocalDateTime.now();
        return new AccountMapper.RecipeRow(
                entity.getId() == null ? 0L : entity.getId(), entity.getName(),
                entity.getPortraitItemId(), entity.getPortraitImageUrl(),
                entity.getCostumeItemId(), entity.getCostumeImageUrl(),
                entity.getPoseItemId(), entity.getPoseImageUrl(),
                entity.getStyleKey(), entity.getCustomPrompt(),
                entity.getCreatedAt() == null ? now : entity.getCreatedAt(),
                entity.getUpdatedAt() == null ? now : entity.getUpdatedAt());
    }
}
