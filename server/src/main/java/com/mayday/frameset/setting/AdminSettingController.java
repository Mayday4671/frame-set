package com.mayday.frameset.setting;

import java.security.Principal;
import java.util.List;
import java.util.Map;

import com.mayday.frameset.studio.PromptOptimizeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 后台全局系统配置管理接口（受 {@code /api/admin/**} 管理员认证与 CSRF 保护）。
 */
@RestController
@RequestMapping("/api/admin/settings")
class AdminSettingController {

    private final SystemSettings settings;
    private final PromptOptimizeService promptOptimizeService;

    AdminSettingController(SystemSettings settings, PromptOptimizeService promptOptimizeService) {
        this.settings = settings;
        this.promptOptimizeService = promptOptimizeService;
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

    /**
     * 使用当前表单参数（或已保存密钥）测试 AI 提示词优化服务连通性。
     */
    @PostMapping("/ai-prompt-optimize/test")
    PromptOptimizeService.TestResult testPromptOptimize(@Valid @RequestBody TestPromptOptimizeRequest request) {
        return promptOptimizeService.testConnection(new PromptOptimizeService.TestRequest(
                request.provider(),
                request.protocol(),
                request.endpoint(),
                request.model(),
                request.apiKey()
        ));
    }

    /** 批量更新系统配置请求体 */
    record UpdateRequest(@NotEmpty @Size(max = 100) Map<String, String> values) {}

    /** 测试 AI 提示词优化连通性请求体 */
    record TestPromptOptimizeRequest(
            @Size(max = 32) String provider,
            @Size(max = 32) String protocol,
            @Size(max = 2000) String endpoint,
            @Size(max = 200) String model,
            @Size(max = 512) String apiKey) {}
}
