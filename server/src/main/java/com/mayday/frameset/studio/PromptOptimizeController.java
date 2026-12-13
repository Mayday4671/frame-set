package com.mayday.frameset.studio;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 角色合成台提示词智能优化公开接口。
 * <p>由后端读取管理员在全局配置中保存的 AI 厂家、模型与密钥完成上游调用，受 IP 窗口限流保护。</p>
 */
@RestController
@RequestMapping("/api/v1/studio")
class PromptOptimizeController {

    private final PromptOptimizeService service;

    PromptOptimizeController(PromptOptimizeService service) {
        this.service = service;
    }

    /**
     * 结合配方参考图、素材说明、画风和草稿生成提示词，按需在同一次优化中附带案例标题。
     */
    @PostMapping("/optimize-prompt")
    ResponseEntity<PromptOptimizeService.OptimizeResult> optimizePrompt(@Valid @RequestBody OptimizePayload payload) {
        List<PromptOptimizeService.ReferenceInput> refs = payload.references() == null
                ? List.of()
                : payload.references().stream()
                .map(r -> new PromptOptimizeService.ReferenceInput(r.role(), r.label(), r.dataUrl(), r.notes()))
                .toList();
        var result = service.optimize(new PromptOptimizeService.OptimizeRequest(
                payload.prompt(),
                payload.styleLabel(),
                payload.expressionLabel(),
                refs,
                payload.includeCaseTitle()
        ));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(result);
    }

    /** 提示词优化请求及关联的参考输入。 */
    record OptimizePayload(
            @NotBlank(message = "请先填写或选择参考素材生成提示词草稿")
            @Size(max = 12000, message = "提示词草稿过长")
            String prompt,
            @Size(max = 80) String styleLabel,
            @Size(max = 80) String expressionLabel,
            @Size(max = 4) List<@Valid ReferencePayload> references,
            boolean includeCaseTitle) {}

    /** 单张参考图的角色与输入内容。 */
    record ReferencePayload(
            @Size(max = 24) String role,
            @Size(max = 160) String label,
            @Size(max = 1_800_000) String dataUrl,
            @Size(max = 2000) String notes) {}
}
