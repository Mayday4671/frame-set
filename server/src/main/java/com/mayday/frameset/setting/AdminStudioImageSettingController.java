package com.mayday.frameset.setting;

import java.security.Principal;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理后台 AI 合成台生图服务商配置接口，提供脱敏配置查询与加密保存。
 */
@RestController
@RequestMapping("/api/admin/settings/studio-images")
class AdminStudioImageSettingController {
    private final StudioImageSettings settings;

    AdminStudioImageSettingController(StudioImageSettings settings) {
        this.settings = settings;
    }

    @GetMapping
    List<StudioImageSettings.ProfileView> profiles() {
        return settings.profiles();
    }

    @PutMapping("/{provider}")
    StudioImageSettings.ProfileView save(@PathVariable String provider, @Valid @RequestBody Update input, Principal user) {
        return settings.save(provider, input.endpoint(), input.model(), input.apiKey(), user.getName());
    }

    record Update(@NotBlank @Size(max = 2000) String endpoint, @NotBlank @Size(max = 200) String model,
                  @Size(max = 512) String apiKey) {}
}
