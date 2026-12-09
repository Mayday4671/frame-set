package com.mayday.frameset.setting;

import java.security.Principal;
import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;

/**
 * 后台全局系统配置管理接口（受 {@code /api/admin/**} 管理员认证与 CSRF 保护）。
 */
@RestController
@RequestMapping("/api/admin/settings")
class AdminSettingController {

    private final SystemSettings settings;

    AdminSettingController(SystemSettings settings) {
        this.settings = settings;
    }

    /**
     * 按分组获取全部全局系统配置项及其当前值。
     */
    @GetMapping
    List<SystemSettings.SettingGroupView> list() {
        return settings.listGroups();
    }

    /**
     * 批量保存全局系统配置变更，并返回最新配置分组视图。
     */
    @PutMapping
    List<SystemSettings.SettingGroupView> update(@Valid @RequestBody UpdateRequest request, Principal user) {
        return settings.update(request.values(), user.getName());
    }

    /** 批量更新系统配置请求体 */
    record UpdateRequest(@NotEmpty @Size(max = 100) Map<String, String> values) {}
}
