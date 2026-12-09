package com.mayday.frameset.setting;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 前台与登录页公开系统配置查询接口（仅暴露允许公开读取的功能开关，不缓存以保证后台修改立即生效）。
 */
@RestController
@RequestMapping("/api/v1/settings")
class PublicSettingController {

    private final SystemSettings settings;

    PublicSettingController(SystemSettings settings) {
        this.settings = settings;
    }

    /**
     * 获取当前公开生效的系统配置开关（如前后台登录滑块开关与问题反馈开关）。
     */
    @GetMapping("/public")
    ResponseEntity<SystemSettings.PublicSettings> publicSettings() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(settings.publicSettings());
    }
}
