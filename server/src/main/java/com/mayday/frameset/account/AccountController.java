package com.mayday.frameset.account;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mayday.frameset.entity.SiteUserCharacterRecipeEntity;
import com.mayday.frameset.entity.SiteUserEntity;
import com.mayday.frameset.entity.SiteUserFavoriteEntity;
import com.mayday.frameset.security.SliderCaptchaService;
import com.mayday.frameset.setting.SystemSettings;

/**
 * 前台用户账号与跨设备收藏 REST 接口。
 * <p>涵盖会话探测、CSRF 令牌下发、邮箱密码注册登录、个人资料/头像维护，以及作品案例、参考素材与角色组合收藏的增删合并。</p>
 */
@Validated
@RestController
@RequestMapping("/api/account")
class AccountController {
    private static final String SLUG = "[a-z0-9-]{1,120}";
    private static final String LIBRARY = "pose|costume|portrait";
    private static final String STYLE_KEY = "realistic|cinematic|anime|render-3d|watercolor";
    private static final int MAX_RECIPES_PER_USER = 100;
    private final Accounts accounts;
    private final AccountSecurity security;
    private final AccountMapper mapper;
    private final SiteUserFavoriteMapper favoriteMapper;
    private final SiteUserCharacterRecipeMapper recipeMapper;
    private final SystemSettings settings;
    private final SliderCaptchaService captcha;

    AccountController(Accounts accounts, AccountSecurity security, AccountMapper mapper,
                      SiteUserFavoriteMapper favoriteMapper, SiteUserCharacterRecipeMapper recipeMapper,
                      SystemSettings settings, SliderCaptchaService captcha) {
        this.accounts = accounts;
        this.security = security;
        this.mapper = mapper;
        this.favoriteMapper = favoriteMapper;
        this.recipeMapper = recipeMapper;
        this.settings = settings;
        this.captcha = captcha;
    }

    /**
     * 查询当前登录态及 Google OAuth2 是否已启用。
     */
    @GetMapping("/session")
    Session session(Authentication authentication) {
        return new Session(Accounts.identity(accounts.current(authentication)), security.googleEnabled());
    }

    /**
     * 获取当前会话的 CSRF Token，供前端写操作附带请求头。
     */
    @GetMapping("/csrf")
    Token csrf(CsrfToken csrf) {
        return new Token(csrf.getHeaderName(), csrf.getToken());
    }

    /**
     * 邮箱密码注册并自动写入登录会话（当全局开启前台滑块验证时先核销一次性滑块凭证）。
     */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    Accounts.Identity register(@Valid @RequestBody Credentials credentials,
                               @RequestHeader(value = "X-Captcha-Ticket", required = false) String captchaTicket,
                               HttpServletRequest request, HttpServletResponse response) {
        verifyUserCaptcha(credentials.captchaTicket(), captchaTicket);
        var account = accounts.register(credentials.email(), credentials.password());
        security.saveSession(account, request, response);
        return Accounts.identity(account);
    }

    /**
     * 邮箱密码登录并签发持久化会话（当全局开启前台滑块验证时先核销一次性滑块凭证）。
     */
    @PostMapping("/login")
    Accounts.Identity login(@Valid @RequestBody Credentials credentials,
                            @RequestHeader(value = "X-Captcha-Ticket", required = false) String captchaTicket,
                            HttpServletRequest request, HttpServletResponse response) {
        verifyUserCaptcha(credentials.captchaTicket(), captchaTicket);
        var account = accounts.signIn(credentials.email(), credentials.password());
        security.saveSession(account, request, response);
        return Accounts.identity(account);
    }

    /** 当全局配置开启前台登录滑块验证时，强制核销一次性滑块凭证 */
    private void verifyUserCaptcha(String bodyTicket, String headerTicket) {
        if (!settings.userLoginCaptchaEnabled()) return;
        String ticket = (headerTicket != null && !headerTicket.isBlank()) ? headerTicket : bodyTicket;
        captcha.requireValidTicket(ticket);
    }

    /**
     * 更新用户昵称、简介与头像（支持上传新头像或移除已上传头像）。
     */
    @PutMapping(path = "/{userId}/profile", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    Accounts.Identity updateProfile(Authentication authentication, @PathVariable long userId,
                                    @RequestParam @NotBlank @Size(max = 40) String displayName,
                                    @RequestParam(defaultValue = "") @Size(max = 160) String bio,
                                    @RequestParam(defaultValue = "false") boolean removeAvatar,
                                    @RequestPart(required = false) MultipartFile avatar) {
        var account = accounts.requireOwner(authentication, userId);
        var name = displayName.strip();
        if (name.isBlank() || name.chars().anyMatch(Character::isISOControl) || removeAvatar && avatar != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请检查填写的个人资料");
        }

        byte[] image = avatar == null ? null : AvatarImages.encode(avatar);
        mapper.updateProfile(userId, account.sessionVersion(), name, bio.strip(), removeAvatar || image != null, image);
        return Accounts.identity(accounts.requireOwner(authentication, userId));
    }

    /**
     * 读取当前登录用户已上传的自定义头像二进制流（仅本人可访问）。
     */
    @GetMapping("/{userId}/avatar")
    ResponseEntity<byte[]> avatar(Authentication authentication, @PathVariable long userId) {
        var account = accounts.requireOwner(authentication, userId);
        var stored = mapper.selectOne(Wrappers.<SiteUserEntity>lambdaQuery()
                .select(SiteUserEntity::getAvatarBytes)
                .eq(SiteUserEntity::getId, userId)
                .eq(SiteUserEntity::getSessionVersion, account.sessionVersion())
                .eq(SiteUserEntity::getEnabled, true));
        if (stored == null || stored.getAvatarBytes() == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG).body(stored.getAvatarBytes());
    }

    /**
     * 获取当前用户已收藏的作品 slug 列表（按收藏时间倒序）。
     */
    @GetMapping("/{userId}/favorites")
    List<String> favorites(Authentication authentication, @PathVariable long userId) {
        return mapper.favorites(requireOwner(authentication, userId));
    }

    /**
     * 将访客本地浏览器收藏批量合并入当前账号（仅保留仍公开可收藏的作品）。
     */
    @PostMapping("/{userId}/favorites/merge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void merge(Authentication authentication, @PathVariable long userId, @Valid @RequestBody Favorites favorites) {
        mapper.saveFavorites(requireOwner(authentication, userId), favorites.slugs());
    }

    /**
     * 收藏单件已发布作品（幂等处理）。
     */
    @PutMapping("/{userId}/favorites/{slug}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void add(Authentication authentication, @PathVariable long userId, @PathVariable @Pattern(regexp = SLUG) String slug) {
        long id = requireOwner(authentication, userId);
        if (mapper.saveFavorites(id, List.of(slug)) == 0 && !mapper.hasFavorite(id, slug)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "作品目前不可收藏");
        }
    }

    /**
     * 取消收藏单件作品。
     */
    @DeleteMapping("/{userId}/favorites/{slug}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(Authentication authentication, @PathVariable long userId, @PathVariable @Pattern(regexp = SLUG) String slug) {
        mapper.removeFavorite(requireOwner(authentication, userId), slug);
    }

    /**
     * 清空当前用户的全部收藏。
     */
    @DeleteMapping("/{userId}/favorites")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clear(Authentication authentication, @PathVariable long userId) {
        favoriteMapper.delete(Wrappers.<SiteUserFavoriteEntity>lambdaQuery()
                .eq(SiteUserFavoriteEntity::getUserId, requireOwner(authentication, userId)));
    }

    /**
     * 获取当前用户收藏的参考素材列表（人像/服装/姿势，按收藏时间倒序）。
     */
    @GetMapping("/{userId}/reference-favorites")
    List<AccountMapper.ReferenceFavoriteRow> referenceFavorites(Authentication authentication, @PathVariable long userId) {
        return mapper.referenceFavorites(requireOwner(authentication, userId));
    }

    /**
     * 批量合并访客本地的参考素材收藏到当前账号。
     */
    @PostMapping("/{userId}/reference-favorites/merge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void mergeReferenceFavorites(Authentication authentication, @PathVariable long userId,
                                 @Valid @RequestBody ReferenceFavoriteBatch batch) {
        long id = requireOwner(authentication, userId);
        for (var item : batch.items()) {
            mapper.saveReferenceFavorite(id, item.itemId(), sanitizeImageUrl(item.imageUrl()));
        }
    }

    /**
     * 收藏单条参考素材（可附带选中的具体视角图片 URL）。
     */
    @PutMapping("/{userId}/reference-favorites/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void addReferenceFavorite(Authentication authentication, @PathVariable long userId,
                              @PathVariable @Min(1) long itemId,
                              @Valid @RequestBody(required = false) ReferenceFavoriteOption option) {
        long id = requireOwner(authentication, userId);
        String imageUrl = option == null ? null : sanitizeImageUrl(option.imageUrl());
        if (mapper.saveReferenceFavorite(id, itemId, imageUrl) == 0 && !mapper.hasReferenceFavorite(id, itemId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "参考素材目前不可收藏");
        }
    }

    /**
     * 取消收藏单条参考素材。
     */
    @DeleteMapping("/{userId}/reference-favorites/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeReferenceFavorite(Authentication authentication, @PathVariable long userId,
                                 @PathVariable @Min(1) long itemId) {
        mapper.removeReferenceFavorite(requireOwner(authentication, userId), itemId);
    }

    /**
     * 清空指定参考图库或全部参考素材收藏。
     */
    @DeleteMapping("/{userId}/reference-favorites")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clearReferenceFavorites(Authentication authentication, @PathVariable long userId,
                                 @RequestParam(required = false) @Pattern(regexp = LIBRARY) String library) {
        mapper.clearReferenceFavorites(requireOwner(authentication, userId), library);
    }

    /**
     * 获取当前用户收藏的角色合成组合列表（按更新时间倒序，最多 100 组）。
     */
    @GetMapping("/{userId}/recipes")
    List<AccountMapper.RecipeRow> recipes(Authentication authentication, @PathVariable long userId) {
        return mapper.listRecipes(requireOwner(authentication, userId));
    }

    /**
     * 新增一条角色合成组合收藏（单用户最多保存 100 组）。
     */
    @PostMapping("/{userId}/recipes")
    @ResponseStatus(HttpStatus.CREATED)
    AccountMapper.RecipeRow createRecipe(Authentication authentication, @PathVariable long userId,
                                         @Valid @RequestBody RecipeInput input) {
        long ownerId = requireOwner(authentication, userId);
        long count = recipeMapper.selectCount(Wrappers.<SiteUserCharacterRecipeEntity>lambdaQuery()
                .eq(SiteUserCharacterRecipeEntity::getUserId, ownerId));
        if (count >= MAX_RECIPES_PER_USER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "最多只能保存 100 组角色组合，请先清理旧组合");
        }
        var entity = buildRecipeEntity(ownerId, input);
        if (entity == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请至少保留一项已发布的参考素材");
        }
        recipeMapper.insert(entity);
        var created = recipeMapper.selectById(entity.getId());
        return toRecipeRow(created);
    }

    /**
     * 将访客本地收藏的角色组合合并入当前账号（按名称、槽位与画风去重，并受单用户 100 组上限保护）。
     */
    @PostMapping("/{userId}/recipes/merge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void mergeRecipes(Authentication authentication, @PathVariable long userId,
                      @Valid @RequestBody RecipeBatch batch) {
        long ownerId = requireOwner(authentication, userId);
        var existing = new ArrayList<>(mapper.listRecipes(ownerId));
        for (var input : batch.recipes()) {
            if (existing.size() >= MAX_RECIPES_PER_USER) break;
            var entity = buildRecipeEntity(ownerId, input);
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

    /**
     * 删除一条用户收藏的角色组合。
     */
    @DeleteMapping("/{userId}/recipes/{recipeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteRecipe(Authentication authentication, @PathVariable long userId, @PathVariable @Min(1) long recipeId) {
        recipeMapper.delete(Wrappers.<SiteUserCharacterRecipeEntity>lambdaQuery()
                .eq(SiteUserCharacterRecipeEntity::getId, recipeId)
                .eq(SiteUserCharacterRecipeEntity::getUserId, requireOwner(authentication, userId)));
    }

    /**
     * 清空当前用户收藏的全部角色组合。
     */
    @DeleteMapping("/{userId}/recipes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clearRecipes(Authentication authentication, @PathVariable long userId) {
        recipeMapper.delete(Wrappers.<SiteUserCharacterRecipeEntity>lambdaQuery()
                .eq(SiteUserCharacterRecipeEntity::getUserId, requireOwner(authentication, userId)));
    }

    /**
     * 校验三槽位参考素材的发布状态与图库归属并构造待入库组合实体；若全部槽位均无效则返回 {@code null}。
     */
    private SiteUserCharacterRecipeEntity buildRecipeEntity(long ownerId, RecipeInput input) {
        Long portraitId = verifiedSlotId(input.portraitItemId(), "portrait");
        Long costumeId = verifiedSlotId(input.costumeItemId(), "costume");
        Long poseId = verifiedSlotId(input.poseItemId(), "pose");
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
    private Long verifiedSlotId(Long itemId, String expectedLibrary) {
        if (itemId == null) return null;
        String library = mapper.findPublishedReferenceLibrary(itemId);
        return expectedLibrary.equals(library) ? itemId : null;
    }

    /**
     * 清洗可选的参考图链接：仅放行不含控制字符的 HTTP/HTTPS 公网地址或站内单斜杠相对路径，其余一律丢弃为 {@code null}。
     */
    private static String sanitizeImageUrl(String value) {
        String trimmed = blankToNull(value);
        if (trimmed == null || trimmed.chars().anyMatch(ch -> Character.isISOControl(ch) || Character.isWhitespace(ch))) {
            return null;
        }
        if (trimmed.startsWith("/") && !trimmed.startsWith("//")) {
            return trimmed;
        }
        try {
            var uri = URI.create(trimmed);
            if (uri.getHost() != null && uri.getUserInfo() == null
                    && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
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
                entity.getId(), entity.getName(),
                entity.getPortraitItemId(), entity.getPortraitImageUrl(),
                entity.getCostumeItemId(), entity.getCostumeImageUrl(),
                entity.getPoseItemId(), entity.getPoseImageUrl(),
                entity.getStyleKey(), entity.getCustomPrompt(),
                entity.getCreatedAt() == null ? now : entity.getCreatedAt(),
                entity.getUpdatedAt() == null ? now : entity.getUpdatedAt());
    }

    private long requireOwner(Authentication authentication, long userId) {
        return accounts.requireOwner(authentication, userId).id();
    }

    record Credentials(@NotBlank @Email @Size(max = 254) String email,
                       @NotBlank @Size(max = 72) String password,
                       @Size(max = 64) String captchaTicket) {}
    record Favorites(@NotNull @Size(min = 1, max = 100) List<@NotNull @Pattern(regexp = SLUG) String> slugs) {}
    record ReferenceFavoriteOption(@Size(max = 2048) String imageUrl) {}
    record ReferenceFavoriteEntry(@NotNull @Min(1) Long itemId, @Size(max = 2048) String imageUrl) {}
    record ReferenceFavoriteBatch(@NotNull @Size(min = 1, max = 100) List<@NotNull @Valid ReferenceFavoriteEntry> items) {}
    record RecipeInput(@NotBlank @Size(max = 120) String name,
                       @Min(1) Long portraitItemId, @Size(max = 2048) String portraitImageUrl,
                       @Min(1) Long costumeItemId, @Size(max = 2048) String costumeImageUrl,
                       @Min(1) Long poseItemId, @Size(max = 2048) String poseImageUrl,
                       @Pattern(regexp = STYLE_KEY) String styleKey,
                       @Size(max = 16000) String customPrompt) {}
    record RecipeBatch(@NotNull @Size(min = 1, max = 50) List<@NotNull @Valid RecipeInput> recipes) {}
    record Session(Accounts.Identity user, boolean googleEnabled) {}
    record Token(String headerName, String token) {}
}
