package com.mayday.frameset.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 限流过滤器单元测试：验证规则匹配、时间窗配额耗尽/重置及 X-Forwarded-For 防伪造策略。
 */
class RateLimitFilterTest {

    @Test
    void matchesProtectedEndpoints() {
        assertThat(RateLimitFilter.matchRule("POST", "/api/admin/auth/login")).isNotNull();
        assertThat(RateLimitFilter.matchRule("POST", "/api/account/login")).isNotNull();
        assertThat(RateLimitFilter.matchRule("POST", "/api/account/register")).isNotNull();
        assertThat(RateLimitFilter.matchRule("POST", "/api/v1/feedback")).isNotNull();
        assertThat(RateLimitFilter.matchRule("GET", "/api/v1/captcha/slider")).isNotNull();
        assertThat(RateLimitFilter.matchRule("GET", "/api/v1/cases")).isNull();
    }

    @Test
    void enforcesWindowQuotaAndResetsAfterWindow() {
        var filter = new RateLimitFilter(null);
        long t0 = 1_000_000L;
        assertThat(filter.tryAcquire("k:1.2.3.4", 2, t0)).isTrue();
        assertThat(filter.tryAcquire("k:1.2.3.4", 2, t0 + 1000)).isTrue();
        assertThat(filter.tryAcquire("k:1.2.3.4", 2, t0 + 2000)).isFalse();
        // 超过 60 秒进入下一窗口后恢复配额
        assertThat(filter.tryAcquire("k:1.2.3.4", 2, t0 + 61_000)).isTrue();
    }

    @Test
    void trustsForwardedHeaderOnlyFromLoopbackProxy() {
        var fromProxy = new MockHttpServletRequest();
        fromProxy.setRemoteAddr("127.0.0.1");
        fromProxy.addHeader("X-Forwarded-For", "203.0.113.5, 10.0.0.1");
        assertThat(RateLimitFilter.resolveClientIp(fromProxy)).isEqualTo("203.0.113.5");

        var directExternal = new MockHttpServletRequest();
        directExternal.setRemoteAddr("198.51.100.7");
        directExternal.addHeader("X-Forwarded-For", "203.0.113.99");
        assertThat(RateLimitFilter.resolveClientIp(directExternal)).isEqualTo("198.51.100.7");
    }
}
