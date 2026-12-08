package com.mayday.frameset;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * 本地演示测试模式开关。
 * <p>仅当同时启用 {@code demo} profile 且服务仅绑定本机回环地址（127.0.0.1 或 ::1）时生效，
 * 避免演示特性（如直接发布测试案例、公开端展示 test_only 数据）被误开启到公网环境。</p>
 */
@Component
public final class LocalTestMode {
    private final boolean enabled;

    public LocalTestMode(Environment environment, @Value("${server.address}") String address) {
        enabled = environment.acceptsProfiles(Profiles.of("demo"))
                && ("127.0.0.1".equals(address) || "::1".equals(address));
    }

    /**
     * 当前是否处于本地测试模式。
     */
    public boolean enabled() {
        return enabled;
    }
}
