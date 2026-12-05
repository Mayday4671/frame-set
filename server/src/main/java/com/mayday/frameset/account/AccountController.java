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
import com.mayday.frameset.LocalTestMode;

@RestController
@RequestMapping("/api/account")
class AccountController {
    private static final String SLUG = "[a-z0-9-]{1,120}";
    private final Accounts accounts;
    private final AccountSecurity security;
    private final AccountMapper mapper;
    private final boolean includeTest;

    AccountController(Accounts accounts, AccountSecurity security, AccountMapper mapper, LocalTestMode testMode) {
        this.accounts = accounts;
        this.security = security;
        this.mapper = mapper;
        this.includeTest = testMode.enabled();
    }

    @GetMapping("/session")
    Session session(Authentication authentication) {
        return new Session(Accounts.identity(accounts.current(authentication)), security.googleEnabled());
    }

    @GetMapping("/csrf")
    Token csrf(CsrfToken csrf) {
        return new Token(csrf.getHeaderName(), csrf.getToken());
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    Accounts.Identity register(@Valid @RequestBody Credentials credentials, HttpServletRequest request, HttpServletResponse response) {
        var account = accounts.register(credentials.email(), credentials.password());
        security.saveSession(account, request, response);
        return Accounts.identity(account);
    }

    @PostMapping("/login")
    Accounts.Identity login(@Valid @RequestBody Credentials credentials, HttpServletRequest request, HttpServletResponse response) {
        var account = accounts.signIn(credentials.email(), credentials.password());
        security.saveSession(account, request, response);
        return Accounts.identity(account);
    }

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

    @GetMapping("/{userId}/avatar")
    ResponseEntity<byte[]> avatar(Authentication authentication, @PathVariable long userId) {
        var account = accounts.requireOwner(authentication, userId);
        var stored = mapper.findAvatar(userId, account.sessionVersion());
        if (stored == null || stored.avatarBytes() == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG).body(stored.avatarBytes());
    }

    @GetMapping("/{userId}/favorites")
    List<String> favorites(Authentication authentication, @PathVariable long userId) {
        return mapper.favorites(requireOwner(authentication, userId), includeTest);
    }

    @PostMapping("/{userId}/favorites/merge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void merge(Authentication authentication, @PathVariable long userId, @Valid @RequestBody Favorites favorites) {
        mapper.saveFavorites(requireOwner(authentication, userId), favorites.slugs(), includeTest);
    }

    @PutMapping("/{userId}/favorites/{slug}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void add(Authentication authentication, @PathVariable long userId, @PathVariable @Pattern(regexp = SLUG) String slug) {
        long id = requireOwner(authentication, userId);
        if (mapper.saveFavorites(id, List.of(slug), includeTest) == 0 && !mapper.hasFavorite(id, slug, includeTest)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "作品目前不可收藏");
        }
    }

    @DeleteMapping("/{userId}/favorites/{slug}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(Authentication authentication, @PathVariable long userId, @PathVariable @Pattern(regexp = SLUG) String slug) {
        mapper.removeFavorite(requireOwner(authentication, userId), slug);
    }

    @DeleteMapping("/{userId}/favorites")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clear(Authentication authentication, @PathVariable long userId) {
        mapper.clearFavorites(requireOwner(authentication, userId));
    }

    private long requireOwner(Authentication authentication, long userId) {
        return accounts.requireOwner(authentication, userId).id();
    }

    record Credentials(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 72) String password) {}
    record Favorites(@NotNull @Size(min = 1, max = 100) List<@NotNull @Pattern(regexp = SLUG) String> slugs) {}
    record Session(Accounts.Identity user, boolean googleEnabled) {}
    record Token(String headerName, String token) {}
}
