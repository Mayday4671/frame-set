package com.mayday.frameset.account;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.web.ServerProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

/**
 * 前台用户安全过滤链配置（拦截 {@code /api/account/**}）。
 * <p>使用基于数据库的持久化 HttpSession 与 CSRF 令牌，并在配置了 Google OAuth2 凭据时启用 PKCE OIDC 登录；
 * 与后台无状态 JWT 鉴权链路完全隔离。</p>
 */
@Configuration(proxyBeanMethods = false)
class AccountSecurity {
    private final String googleClientId;
    private final String googleClientSecret;
    private final String googleRedirectUri;
    private final int signedInSessionSeconds;
    private final HttpSessionSecurityContextRepository sessions = new HttpSessionSecurityContextRepository();
    private final HttpSessionCsrfTokenRepository csrf = new HttpSessionCsrfTokenRepository();

    AccountSecurity(@Value("${frameset.google.client-id}") String googleClientId,
                    @Value("${frameset.google.client-secret}") String googleClientSecret,
                    @Value("${frameset.google.redirect-uri}") String googleRedirectUri,
                    ServerProperties serverProperties) {
        this.googleClientId = googleClientId;
        this.googleClientSecret = googleClientSecret;
        this.googleRedirectUri = googleRedirectUri;
        this.signedInSessionSeconds = Math.toIntExact(serverProperties.getServlet().getSession().getCookie().getMaxAge().toSeconds());
        sessions.setSpringSecurityContextKey("FRAMESET_USER_SESSION");
        csrf.setSessionAttributeName("FRAMESET_USER_CSRF");
    }

    /**
     * 判断 Google OAuth2 所需的三个配置项是否均已提供。
     */
    boolean googleEnabled() {
        return !googleClientId.isBlank() && !googleClientSecret.isBlank() && !googleRedirectUri.isBlank();
    }

    /**
     * 构建前台账号安全过滤链，配置放行端点、CSRF 校验、登出及可选的 Google OIDC 回调流程。
     */
    @Bean
    @Order(2)
    SecurityFilterChain accountSecurityFilterChain(HttpSecurity http, Accounts accounts, AccountMapper mapper) throws Exception {
        http.securityMatcher("/api/account/**")
                .securityContext(context -> context.securityContextRepository(sessions))
                .requestCache(AbstractHttpConfigurer::disable)
                .csrf(options -> options.csrfTokenRepository(csrf))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/account/session", "/api/account/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/account/login", "/api/account/register").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/account/oauth2/**").permitAll()
                        .anyRequest().hasRole("USER"))
                .exceptionHandling(errors -> errors.authenticationEntryPoint((request, response, exception) ->
                        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED)))
                .logout(logout -> logout.logoutUrl("/api/account/logout")
                        .logoutSuccessHandler((request, response, authentication) ->
                                response.setStatus(HttpServletResponse.SC_NO_CONTENT)));

        if (googleEnabled()) {
            var google = CommonOAuth2Provider.GOOGLE.getBuilder("google")
                    .clientId(googleClientId).clientSecret(googleClientSecret).redirectUri(googleRedirectUri)
                    .clientSettings(ClientRegistration.ClientSettings.builder().requireProofKey(true).build())
                    .scope("openid", "email", "profile").build();
            var oidc = new OidcUserService();
            http.oauth2Login(oauth -> oauth
                    .clientRegistrationRepository(new InMemoryClientRegistrationRepository(google))
                    .authorizedClientRepository(new NoGoogleTokenStorage())
                    .authorizationEndpoint(endpoint -> endpoint.baseUri("/api/account/oauth2/authorization"))
                    .redirectionEndpoint(endpoint -> endpoint.baseUri("/api/account/oauth2/callback/*"))
                    .userInfoEndpoint(info -> info.oidcUserService(request -> {
                        var identity = oidc.loadUser(request);
                        accounts.signInWithGoogle(identity, accounts.current(SecurityContextHolder.getContext().getAuthentication()));
                        return identity;
                    }))
                    .successHandler((request, response, authentication) -> {
                        var account = mapper.findByGoogleSubject(((OidcUser) authentication.getPrincipal()).getSubject());
                        if (account == null || !account.enabled()) {
                            sessions.saveContext(SecurityContextHolder.createEmptyContext(), request, response);
                            response.sendRedirect("/account?google=account_disabled");
                            return;
                        }
                        saveSession(account, request, response);
                        response.sendRedirect("/account");
                    })
                    .failureHandler((request, response, error) -> {
                        var code = error instanceof OAuth2AuthenticationException oauthError ? oauthError.getError().getErrorCode() : "";
                        var reason = switch (code) {
                            case "google_unverified", "google_link_required", "google_email_mismatch", "account_disabled", "access_denied" -> code;
                            default -> "failed";
                        };
                        response.sendRedirect("/account?google=" + reason);
                    }));
        }
        return http.build();
    }

    /**
     * 登录后轮换 Session ID（防止会话固定攻击）、写入持久化安全上下文、设置 30 天有效期并刷新 CSRF Token。
     */
    void saveSession(AccountMapper.Account account, HttpServletRequest request, HttpServletResponse response) {
        if (request.getSession(false) != null) request.changeSessionId();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(Accounts.authentication(account));
        SecurityContextHolder.setContext(context);
        sessions.saveContext(context, request, response);
        request.getSession().setMaxInactiveInterval(signedInSessionSeconds);
        csrf.saveToken(null, request, response);
    }

    /**
     * 空实现的 OAuth2 客户端令牌仓库：仅用 Google 做一次身份认证，不在本地持久保存 Google Access/Refresh Token。
     */
    private static class NoGoogleTokenStorage implements OAuth2AuthorizedClientRepository {
        @Override
        public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(String id, Authentication principal, HttpServletRequest request) {
            return null;
        }

        @Override
        public void saveAuthorizedClient(OAuth2AuthorizedClient client, Authentication principal,
                                         HttpServletRequest request, HttpServletResponse response) {}

        @Override
        public void removeAuthorizedClient(String id, Authentication principal,
                                           HttpServletRequest request, HttpServletResponse response) {}
    }
}
