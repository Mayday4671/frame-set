package com.mayday.frameset.account;

import java.io.Serializable;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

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

@Service
class Accounts {
    private final AccountMapper mapper;
    private final PasswordEncoder passwords;
    private final String unusedPassword;

    Accounts(AccountMapper mapper, PasswordEncoder passwords) {
        this.mapper = mapper;
        this.passwords = passwords;
        this.unusedPassword = passwords.encode(java.util.UUID.randomUUID().toString());
    }

    AccountMapper.Account register(String email, String password) {
        if (password.length() < 8 || !fitsBcrypt(password)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密码至少 8 个字符，最多 72 个 UTF-8 字节");
        }
        var normalized = normalizeEmail(email);
        try {
            mapper.register(normalized, passwords.encode(password));
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "邮箱已注册，请登录");
        }
        return mapper.findByEmail(normalized);
    }

    AccountMapper.Account signIn(String email, String password) {
        var account = mapper.findByEmail(normalizeEmail(email));
        var hash = account == null || account.passwordHash() == null ? unusedPassword : account.passwordHash();
        if (!fitsBcrypt(password) || !passwords.matches(password, hash) || account == null
                || account.passwordHash() == null || !account.enabled()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "邮箱或密码不正确，或账号已停用");
        }
        return account;
    }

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
                mapper.linkGoogle(signedIn.id(), subject);
            } else {
                if (mapper.findByEmail(email) != null) throw new OAuth2AuthenticationException("google_link_required");
                mapper.registerGoogle(email, subject);
            }
        } catch (DuplicateKeyException ex) {
            // A callback in another tab may have already linked the same identity.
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

    AccountMapper.Account current(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof SessionUser user)) return null;
        var account = mapper.findById(user.id());
        return account != null && account.enabled() && account.sessionVersion() == user.version() ? account : null;
    }

    AccountMapper.Account requireOwner(Authentication authentication, long userId) {
        var account = current(authentication);
        if (account == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        if (account.id() != userId) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return account;
    }

    static Authentication authentication(AccountMapper.Account account) {
        return UsernamePasswordAuthenticationToken.authenticated(new SessionUser(account.id(), account.sessionVersion()),
                null, AuthorityUtils.createAuthorityList("ROLE_USER"));
    }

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

    record SessionUser(long id, int version) implements Serializable {}
    record Identity(long id, String email, boolean passwordLogin, boolean googleLogin, String displayName, String bio,
                    String avatarUrl) {}
}
