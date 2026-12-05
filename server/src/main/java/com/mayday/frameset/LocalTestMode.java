package com.mayday.frameset;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

@Component
public final class LocalTestMode {
    private final boolean enabled;

    public LocalTestMode(Environment environment, @Value("${server.address}") String address) {
        enabled = environment.acceptsProfiles(Profiles.of("demo"))
                && ("127.0.0.1".equals(address) || "::1".equals(address));
    }

    public boolean enabled() {
        return enabled;
    }
}
