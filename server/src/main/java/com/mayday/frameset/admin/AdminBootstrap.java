package com.mayday.frameset.admin;

import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 初始管理员账号引导组件。
 * <p>应用启动时若通过环境变量配置了 {@code FRAMESET_ADMIN_PASSWORD} 且对应账号尚不存在，
 * 则按 BCrypt 哈希创建初始管理员；已存在账号不会覆盖其现有口令。</p>
 */
@Component
class AdminBootstrap implements ApplicationRunner {

    private final String username;
    private final String password;
    private final AdminMapper admins;
    private final PasswordEncoder encoder;

    AdminBootstrap(@Value("${frameset.admin.bootstrap-username}") String username,
                   @Value("${frameset.admin.bootstrap-password}") String password,
                   AdminMapper admins, PasswordEncoder encoder) {
        this.username = username.trim();
        this.password = password;
        this.admins = admins;
        this.encoder = encoder;
    }

    /** 初始化管理员账号，避免覆盖已有账号的凭据。 */
    @Override
    public void run(ApplicationArguments args) {
        if (password.isEmpty()) return;

        if (!username.matches("[a-zA-Z0-9._-]{3,48}")) {
            throw new IllegalArgumentException("管理员账号须为 3–48 位字母、数字、点、下划线或连字符");
        }
        if (admins.findAccount(username) != null) return;

        if (password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("初始管理员口令须至少 12 个字符，且 UTF-8 编码不超过 72 字节");
        }
        admins.createAccount(username, encoder.encode(password));
    }
}
