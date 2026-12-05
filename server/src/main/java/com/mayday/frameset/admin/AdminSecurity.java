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

@Configuration(proxyBeanMethods = false)
class AdminSecurity {
    private static final String AUTH_PATH = "/api/admin/auth";
    private static final String LOGIN = AUTH_PATH + "/login";
    private static final String REFRESH = AUTH_PATH + "/refresh";
    private static final String LOGOUT = AUTH_PATH + "/logout";
    private static final String CSRF = AUTH_PATH + "/csrf";


    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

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
