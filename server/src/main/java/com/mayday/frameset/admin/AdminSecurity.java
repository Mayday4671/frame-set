package com.mayday.frameset.admin;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 管理后台安全过滤链配置（拦截 {@code /api/admin/**}）。
 * <p>采用完全无状态策略（不创建 HttpSession）：认证凭据通过 HttpOnly JWT Access/Refresh Cookie 传递，
 * 写请求结合 CookieCsrfTokenRepository 校验 CSRF 令牌。</p>
 */
@Configuration(proxyBeanMethods = false)
class AdminSecurity {
    private static final String AUTH_PATH = "/api/admin/auth";
    private static final String LOGIN = AUTH_PATH + "/login";
    private static final String REFRESH = AUTH_PATH + "/refresh";
    private static final String LOGOUT = AUTH_PATH + "/logout";
    private static final String CSRF = AUTH_PATH + "/csrf";


    /**
     * 全站共享的 BCrypt 密码编码器（工作因子 12），同时服务于管理员与前台邮箱用户。
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    /**
     * 按管理员用户名加载账号与 BCrypt 口令哈希，供后台表单登录认证使用。
     */
    @Bean
    UserDetailsService adminUsers(AdminMapper mapper) {
        return username -> {
            var account = mapper.findAccount(username);
            if (account == null) {
                throw new UsernameNotFoundException("Unknown administrator");
            }
            return User.withUsername(account.username())
                    .password(account.passwordHash())
                    .roles("ADMIN")
                    .disabled(!account.enabled())
                    .build();
        };
    }

    /**
     * 构建后台安全过滤链：放行 CSRF/登录/刷新/退出端点，其余接口强制要求 {@code ROLE_ADMIN}。
     */
    @Bean
    SecurityFilterChain adminSecurityFilterChain(HttpSecurity http, AdminTokens tokens,
            @Value("${server.servlet.session.cookie.secure}") boolean secure) throws Exception {
        var csrf = new CookieCsrfTokenRepository();
        csrf.setCookieName(AdminTokens.CSRF_COOKIE);
        csrf.setCookieCustomizer(cookie -> cookie.path("/").httpOnly(true).sameSite("Lax").secure(secure));

        return http.securityMatcher("/api/admin/**")
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, CSRF).permitAll()
                        .requestMatchers(HttpMethod.POST, LOGIN, REFRESH, LOGOUT).permitAll()
                        .anyRequest().hasRole("ADMIN"))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(context -> context.securityContextRepository(new NullSecurityContextRepository()))
                .requestCache(AbstractHttpConfigurer::disable)
                .csrf(config -> config.csrfTokenRepository(csrf))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) ->
                                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED)))
                .addFilterBefore(new AdminAccessFilter(tokens), UsernamePasswordAuthenticationFilter.class)
                .formLogin(login -> login
                        .loginProcessingUrl(LOGIN)
                        .successHandler((request, response, authentication) -> {
                            tokens.login(authentication.getName(), response);
                            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                        })
                        .failureHandler((request, response, exception) ->
                                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED)))
                .logout(AbstractHttpConfigurer::disable)
                .build();
    }

    /**
     * 从 HttpOnly Cookie 解析后台 Access Token 并校验数据库授权记录有效性的过滤器。
     */
    private static final class AdminAccessFilter extends OncePerRequestFilter {
        private final AdminTokens tokens;

        private AdminAccessFilter(AdminTokens tokens) {
            this.tokens = tokens;
        }

        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
            String path = request.getServletPath();
            return HttpMethod.GET.matches(request.getMethod()) && CSRF.equals(path)
                    || HttpMethod.POST.matches(request.getMethod())
                            && (LOGIN.equals(path) || REFRESH.equals(path) || LOGOUT.equals(path));
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            String username = tokens.authenticate(request);
            if (username != null) {
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(username, null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
                SecurityContextHolder.setContext(context);
            }
            chain.doFilter(request, response);
        }
    }
}
