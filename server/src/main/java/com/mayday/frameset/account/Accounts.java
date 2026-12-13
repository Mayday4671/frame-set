package com.mayday.frameset.account;

import java.io.Serializable;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mayday.frameset.entity.SiteUserEntity;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * 前台用户账号领域服务。
 * <p>封装邮箱密码注册/登录（含防计时枚举的虚拟 BCrypt 校验）、Google OIDC 注册与账号关联、
 * 会话版本号校验以及对外用户身份视图拼装。</p>
 */
@Service
class Accounts {
    private final AccountMapper mapper;
    private final PasswordEncoder passwords;
    /** 账号不存在或无密码时参与比对的随机 BCrypt 哈希，降低登录耗时差异导致的用户枚举风险 */
    private final String unusedPassword;

    Accounts(AccountMapper mapper, PasswordEncoder passwords) {
        this.mapper = mapper;
        this.passwords = passwords;
        this.unusedPassword = passwords.encode(java.util.UUID.randomUUID().toString());
    }

    /**
     * 校验密码长度（8 字符以上且不超过 BCrypt 72 字节上限）并注册邮箱账号。
     */
    AccountMapper.Account register(String email, String password) {
        if (password.length() < 8 || !fitsBcrypt(password)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密码至少 8 个字符，最多 72 个 UTF-8 字节");
        }
        var normalized = normalizeEmail(email);
        try {
            var entity = new SiteUserEntity();
            entity.setEmail(normalized);
            entity.setPasswordHash(passwords.encode(password));
            mapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "邮箱已注册，请登录");
        }
        return mapper.findByEmail(normalized);
    }

    /**
     * 校验邮箱与密码并确认账号处于启用状态；无论账号是否存在均执行一次 BCrypt 比对。
     */
    AccountMapper.Account signIn(String email, String password) {
        var account = mapper.findByEmail(normalizeEmail(email));
        var hash = account == null || account.passwordHash() == null ? unusedPassword : account.passwordHash();
        if (!fitsBcrypt(password) || !passwords.matches(password, hash) || account == null
                || account.passwordHash() == null || !account.enabled()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "邮箱或密码不正确，或账号已停用");
        }
        return account;
    }

    /**
     * 处理 Google OIDC 登录或已登录账号绑定 Google 身份。
     * <p>若未登录且同邮箱已用密码注册，则拒绝自动合并并提示先密码登录后在账号页主动关联，防止账号劫持。</p>
     */
    void signInWithGoogle(OidcUser google, AccountMapper.Account signedIn) {
        if (!Boolean.TRUE.equals(google.getEmailVerified()) || google.getEmail() == null
                || google.getEmail().isBlank() || google.getEmail().length() > 254) {
            throw new OAuth2AuthenticationException("google_unverified");
        }
        var email = normalizeEmail(google.getEmail());
        var subject = google.getSubject();
        var existing = mapper.findByGoogleSubject(subject);
        if (existing != null) {
            updateGoogleProfile(verifyGoogleAccount(existing, signedIn), google);
            return;
        }

        try {
            if (signedIn != null) {
                if (!signedIn.email().equals(email)) throw new OAuth2AuthenticationException("google_email_mismatch");
                mapper.update(null, Wrappers.<SiteUserEntity>lambdaUpdate()
                        .set(SiteUserEntity::getGoogleSubject, subject)
                        .eq(SiteUserEntity::getId, signedIn.id())
                        .isNull(SiteUserEntity::getGoogleSubject)
                        .eq(SiteUserEntity::getEnabled, true));
            } else {
                if (mapper.findByEmail(email) != null) throw new OAuth2AuthenticationException("google_link_required");
                var entity = new SiteUserEntity();
                entity.setEmail(email);
                entity.setGoogleSubject(subject);
                mapper.insert(entity);
            }
        } catch (DuplicateKeyException ex) {
            // 其他标签页同时发起回调时可能已完成关联或注册，忽略唯一键冲突后重新查询确认状态。
        }
        updateGoogleProfile(verifyGoogleAccount(mapper.findByGoogleSubject(subject), signedIn), google);
    }

    private void updateGoogleProfile(AccountMapper.Account account, OidcUser google) {
        var name = google.getFullName();
        if (name != null) {
            name = shorten(name.strip(), 40);
            if (name.isBlank() || name.chars().anyMatch(Character::isISOControl)) name = null;
        }
        mapper.updateGoogleProfile(account.id(), google.getSubject(), name, googleAvatar(google.getPicture()));
    }

    /**
     * 校验 Google 头像地址仅允许来自 {@code *.googleusercontent.com} 的 HTTPS 链接，避免外部任意 URL 注入。
     */
    private static String googleAvatar(String picture) {
        if (picture == null || picture.length() > 2048) return null;
        try {
            var url = URI.create(picture);
            return "https".equals(url.getScheme()) && url.getHost() != null && url.getHost().endsWith(".googleusercontent.com")
                    && url.getUserInfo() == null && url.getPort() == -1 ? picture : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private AccountMapper.Account verifyGoogleAccount(AccountMapper.Account account, AccountMapper.Account signedIn) {
        if (account == null) throw new OAuth2AuthenticationException("google_link_required");
        if (!account.enabled()) throw new OAuth2AuthenticationException("account_disabled");
        if (signedIn != null && signedIn.id() != account.id()) {
            throw new OAuth2AuthenticationException("google_email_mismatch");
        }
        return account;
    }

    /**
     * 从当前认证上下文解析有效用户，并核对账号启用状态及 {@code sessionVersion}（停用后旧会话立即失效）。
     */
    AccountMapper.Account current(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof SessionUser user)) return null;
        var account = mapper.findById(user.id());
        return account != null && account.enabled() && account.sessionVersion() == user.version() ? account : null;
    }

    /**
     * 要求当前请求已登录且操作目标 {@code userId} 与登录用户一致，否则返回 401/403。
     */
    AccountMapper.Account requireOwner(Authentication authentication, long userId) {
        var account = current(authentication);
        if (account == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        if (account.id() != userId) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return account;
    }

    /**
     * 构造存入 Spring Session 的轻量化认证对象（仅保存 userId 与 sessionVersion）。
     */
    static Authentication authentication(AccountMapper.Account account) {
        return UsernamePasswordAuthenticationToken.authenticated(new SessionUser(account.id(), account.sessionVersion()),
                null, AuthorityUtils.createAuthorityList("ROLE_USER"));
    }

    /**
     * 将数据库用户记录转换为前端展示视图：自定义头像优先于 Google 头像，自定义昵称优先于邮箱前缀。
     */
    static Identity identity(AccountMapper.Account account) {
        if (account == null) return null;
        var name = account.displayName() == null ? shorten(account.email().split("@", 2)[0], 40) : account.displayName();
        var avatar = account.uploadedAvatar() ? "/api/account/" + account.id() + "/avatar?v=" + account.avatarVersion()
                : account.showGoogleAvatar() ? account.googleAvatarUrl() : null;
        return new Identity(account.id(), account.email(), account.passwordHash() != null, account.googleSubject() != null,
                name, account.bio(), avatar);
    }

    private static String shorten(String value, int maxLength) {
        int end = value.offsetByCodePoints(0, Math.min(value.codePointCount(0, value.length()), maxLength));
        return value.substring(0, end);
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean fitsBcrypt(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    /** 会话中保留的用户标识与登录版本。 */
    record SessionUser(long id, int version) implements Serializable {}
    /** 对外展示的用户资料与登录方式。 */
    record Identity(long id, String email, boolean passwordLogin, boolean googleLogin, String displayName, String bio,
                    String avatarUrl) {}
}
