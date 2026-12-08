package com.mayday.frameset.account;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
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
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mayday.frameset.LocalTestMode;
import com.mayday.frameset.entity.SiteUserEntity;
import com.mayday.frameset.entity.SiteUserFavoriteEntity;

/**
 * 前台用户账号与跨设备收藏 REST 接口。
 * <p>涵盖会话探测、CSRF 令牌下发、邮箱密码注册登录、个人资料/头像维护及个人收藏增删合并。</p>
 */
@RestController
@RequestMapping("/api/account")
class AccountController {
    private static final String SLUG = "[a-z0-9-]{1,120}";
    private final Accounts accounts;
    private final AccountSecurity security;
    private final AccountMapper mapper;
    private final SiteUserFavoriteMapper favoriteMapper;
    private final boolean includeTest;

    AccountController(Accounts accounts, AccountSecurity security, AccountMapper mapper,
                      SiteUserFavoriteMapper favoriteMapper, LocalTestMode testMode) {
        this.accounts = accounts;
        this.security = security;
        this.mapper = mapper;
        this.favoriteMapper = favoriteMapper;
        this.includeTest = testMode.enabled();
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
     * 邮箱密码注册并自动写入登录会话。
     */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    Accounts.Identity register(@Valid @RequestBody Credentials credentials, HttpServletRequest request, HttpServletResponse response) {
        var account = accounts.register(credentials.email(), credentials.password());
        security.saveSession(account, request, response);
        return Accounts.identity(account);
    }

    /**
     * 邮箱密码登录并签发持久化会话。
     */
    @PostMapping("/login")
    Accounts.Identity login(@Valid @RequestBody Credentials credentials, HttpServletRequest request, HttpServletResponse response) {
        var account = accounts.signIn(credentials.email(), credentials.password());
        security.saveSession(account, request, response);
        return Accounts.identity(account);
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
        return mapper.favorites(requireOwner(authentication, userId), includeTest);
    }

    /**
     * 将访客本地浏览器收藏批量合并入当前账号（仅保留仍公开可收藏的作品）。
     */
    @PostMapping("/{userId}/favorites/merge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void merge(Authentication authentication, @PathVariable long userId, @Valid @RequestBody Favorites favorites) {
        mapper.saveFavorites(requireOwner(authentication, userId), favorites.slugs(), includeTest);
    }

    /**
     * 收藏单件已发布作品（幂等处理）。
     */
    @PutMapping("/{userId}/favorites/{slug}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void add(Authentication authentication, @PathVariable long userId, @PathVariable @Pattern(regexp = SLUG) String slug) {
        long id = requireOwner(authentication, userId);
        if (mapper.saveFavorites(id, List.of(slug), includeTest) == 0 && !mapper.hasFavorite(id, slug, includeTest)) {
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

    private long requireOwner(Authentication authentication, long userId) {
        return accounts.requireOwner(authentication, userId).id();
    }

    record Credentials(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 72) String password) {}
    record Favorites(@NotNull @Size(min = 1, max = 100) List<@NotNull @Pattern(regexp = SLUG) String> slugs) {}
    record Session(Accounts.Identity user, boolean googleEnabled) {}
    record Token(String headerName, String token) {}
}
