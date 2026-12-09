package com.mayday.frameset.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * 兜底公开接口与默认拒绝安全过滤链（最低优先级，处理未匹配 {@code /api/admin/**} 与 {@code /api/account/**} 的请求）。
 * <p>显式放行公开只读接口、匿名反馈与滑块验证码端点，确保所有公开接口统一附加默认安全响应头，其余未知路径默认拒绝。</p>
 */
@Configuration(proxyBeanMethods = false)
class PublicSecurity {

    /**
     * 构建兜底安全过滤链：无状态、仅放行白名单公开端点，其余路径默认拒绝。
     */
    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE)
    SecurityFilterChain publicFallbackSecurityFilterChain(HttpSecurity http) throws Exception {
        return http
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/v1/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/feedback", "/api/v1/captcha/slider/verify", "/api/v1/studio/optimize-prompt").permitAll()
                        .anyRequest().denyAll())
                .build();
    }
}
