package com.mayday.frameset.admin;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@DependsOnDatabaseInitialization
class AdminTokens {
    static final String CSRF_COOKIE = "FRAMESET_ADMIN_CSRF";

    private static final String ACCESS_COOKIE = "FRAMESET_ADMIN_ACCESS";
    private static final String REFRESH_COOKIE = "FRAMESET_ADMIN_REFRESH";
    private static final String TOKEN_PRINCIPAL = "frameset-admin";
    private static final String GRANT_ID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final Pattern ID_PATTERN = Pattern.compile(GRANT_ID);
    private static final Pattern REFRESH_PATTERN = Pattern.compile("(" + GRANT_ID + ")\\.([0-9]{1,18})\\.[A-Za-z0-9_-]{43}");
    private static final Duration REFRESH_LIFETIME = Duration.ofMinutes(30);
    private static final Duration REFRESH_GRACE = Duration.ofSeconds(15);
    private static final String HMAC = "HmacSHA256";

    private final JdbcTemplate db;
    private final Duration accessLifetime;
    private final boolean secure;
    private final SecretKey refreshKey;
    private final JwtEncoder encoder;
    private final NimbusJwtDecoder decoder;

    AdminTokens(JdbcTemplate db,
                @Value("${frameset.admin.access-token-seconds:300}") long accessSeconds,
                @Value("${server.servlet.session.cookie.secure}") boolean secure) {
        this.db = db;
        this.accessLifetime = Duration.ofSeconds(accessSeconds);
        if (accessSeconds < 1 || accessLifetime.compareTo(REFRESH_LIFETIME) >= 0) {
            throw new IllegalArgumentException("Admin access token lifetime must be positive and shorter than the refresh lifetime");
        }
        this.secure = secure;
        var keys = db.queryForObject("SELECT signing_key, refresh_key FROM admin_auth_key WHERE id = 1",
                (rs, row) -> new TokenKeys(rs.getBytes("signing_key"), rs.getBytes("refresh_key")));
        var signingKey = new SecretKeySpec(keys.signingKey(), HMAC);
        this.refreshKey = new SecretKeySpec(keys.refreshKey(), HMAC);
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(signingKey));
        this.decoder = NimbusJwtDecoder.withSecretKey(signingKey).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(Duration.ZERO), new JwtIssuerValidator(TOKEN_PRINCIPAL),
                new JwtClaimValidator<List<String>>("aud", List.of(TOKEN_PRINCIPAL)::equals),
                new JwtClaimValidator<String>("sid", value -> value != null && ID_PATTERN.matcher(value).matches()),
                new JwtClaimValidator<String>("sub", value -> value != null && !value.isBlank()),
                new JwtClaimValidator<Instant>("exp", Objects::nonNull),
                new JwtClaimValidator<Instant>("iat", Objects::nonNull)));
    }

    void login(String username, HttpServletResponse response) {
        Instant now = Instant.now();
        String id = UUID.randomUUID().toString();
        db.update("INSERT INTO admin_auth_grant (id, username, generation, previous_valid_until, expires_at) VALUES (?, ?, 0, 0, ?)",
                id, username, now.plus(REFRESH_LIFETIME).toEpochMilli());
        issue(id, username, 0, now, response);
    }

    @Scheduled(initialDelay = 15, fixedDelay = 15, timeUnit = TimeUnit.MINUTES)
    void deleteExpiredGrants() {
        db.update("DELETE FROM admin_auth_grant WHERE expires_at <= ?", Instant.now().toEpochMilli());
    }

    String authenticate(HttpServletRequest request) {
        Jwt access = readAccess(request);
        if (access == null) return null;
        return db.query("""
                SELECT g.username FROM admin_auth_grant g JOIN admin_user u ON u.username = g.username
                WHERE g.id = ? AND g.username = ? AND g.expires_at > ? AND u.enabled = TRUE
                """, (rs, row) -> rs.getString(1), access.getClaimAsString("sid"), access.getSubject(),
                Instant.now().toEpochMilli()).stream().findFirst().orElse(null);
    }

    @Transactional
    public boolean refresh(HttpServletRequest request, HttpServletResponse response) {
        RefreshToken token = readRefresh(request);
        if (token == null) return false;
        Grant grant = lockGrant(token.id());
        Instant now = Instant.now();
        long nowMillis = now.toEpochMilli();
        if (grant == null || !grant.enabled() || !grant.accepts(token, nowMillis)) return false;

        long generation = grant.generation();
        long previousValidUntil = grant.previousValidUntil();
        // Exchanges in the grace period all return the same successor token.
        if (previousValidUntil <= nowMillis) {
            generation++;
            previousValidUntil = now.plus(REFRESH_GRACE).toEpochMilli();
        }
        db.update("UPDATE admin_auth_grant SET generation = ?, previous_valid_until = ?, expires_at = ? WHERE id = ?",
                generation, previousValidUntil, now.plus(REFRESH_LIFETIME).toEpochMilli(), token.id());
        issue(token.id(), grant.username(), generation, now, response);
        return true;
    }

    @Transactional
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        RefreshToken token = readRefresh(request);
        Grant grant = token == null ? null : lockGrant(token.id());
        if (grant != null && grant.accepts(token, Instant.now().toEpochMilli())) {
            db.update("DELETE FROM admin_auth_grant WHERE id = ?", token.id());
        } else {
            Jwt access = readAccess(request);
            if (access != null) {
                db.update("DELETE FROM admin_auth_grant WHERE id = ? AND username = ?",
                        access.getClaimAsString("sid"), access.getSubject());
            }
        }
        setCookie(response, ACCESS_COOKIE, "", Duration.ZERO);
        setCookie(response, REFRESH_COOKIE, "", Duration.ZERO);
    }

    private Grant lockGrant(String id) {
        return db.query("""
                SELECT g.username, g.generation, g.previous_valid_until, g.expires_at, u.enabled
                FROM admin_auth_grant g JOIN admin_user u ON u.username = g.username WHERE g.id = ? FOR UPDATE
                """, (rs, row) -> new Grant(rs.getString("username"), rs.getLong("generation"),
                rs.getLong("previous_valid_until"), rs.getLong("expires_at"), rs.getBoolean("enabled")), id)
                .stream().findFirst().orElse(null);
    }

    private void issue(String grant, String username, long generation, Instant now, HttpServletResponse response) {
        var claims = JwtClaimsSet.builder().issuer(TOKEN_PRINCIPAL).audience(List.of(TOKEN_PRINCIPAL))
                .subject(username).claim("sid", grant).issuedAt(now).expiresAt(now.plus(accessLifetime)).build();
        String access = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        setCookie(response, ACCESS_COOKIE, access, accessLifetime);
        setCookie(response, REFRESH_COOKIE, refreshValue(grant, generation), REFRESH_LIFETIME);
    }

    private Jwt readAccess(HttpServletRequest request) {
        String value = readCookie(request, ACCESS_COOKIE);
        if (value == null || value.isEmpty()) return null;
        try {
            return decoder.decode(value);
        } catch (JwtException ex) {
            return null;
        }
    }

    private RefreshToken readRefresh(HttpServletRequest request) {
        String value = readCookie(request, REFRESH_COOKIE);
        if (value == null) return null;
        var parts = REFRESH_PATTERN.matcher(value);
        if (!parts.matches()) return null;
        String id = parts.group(1);
        long generation = Long.parseLong(parts.group(2));
        if (!MessageDigest.isEqual(value.getBytes(StandardCharsets.US_ASCII),
                refreshValue(id, generation).getBytes(StandardCharsets.US_ASCII))) return null;
        return new RefreshToken(id, generation);
    }

    // The separate key makes refresh tokens reproducible for concurrent exchanges without storing them in the database.
    private String refreshValue(String id, long generation) {
        String prefix = id + "." + generation;
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(refreshKey);
            return prefix + "." + Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(prefix.getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Could not authenticate admin refresh token", ex);
        }
    }

    private static String readCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        return cookies == null ? null : Arrays.stream(cookies).filter(cookie -> name.equals(cookie.getName()))
                .map(Cookie::getValue).findFirst().orElse(null);
    }

    private void setCookie(HttpServletResponse response, String name, String value, Duration maxAge) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(name, value)
                .path("/").httpOnly(true).secure(secure).sameSite("Lax").maxAge(maxAge).build().toString());
    }

    private record TokenKeys(byte[] signingKey, byte[] refreshKey) { }

    private record RefreshToken(String id, long generation) { }

    private record Grant(String username, long generation, long previousValidUntil, long expiresAt, boolean enabled) {
        boolean accepts(RefreshToken token, long now) {
            return expiresAt > now && (token.generation() == generation
                    || token.generation() == generation - 1 && previousValidUntil > now);
        }
    }
}
