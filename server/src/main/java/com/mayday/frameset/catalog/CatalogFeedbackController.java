package com.mayday.frameset.catalog;

import com.mayday.frameset.setting.SystemSettings;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/**
 * 前台公开图库问题与版权反馈提交接口（受全局反馈开关与限流过滤器保护）。
 */
@RestController
class CatalogFeedbackController {
    private final CatalogMapper catalogMapper;
    private final SystemSettings settings;

    CatalogFeedbackController(CatalogMapper catalogMapper, SystemSettings settings) {
        this.catalogMapper = catalogMapper;
        this.settings = settings;
    }

    @PostMapping("/api/v1/feedback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void submit(@RequestBody @Valid Feedback input) {
        if (!settings.feedbackEnabled()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "系统暂未开放问题反馈提交");
        }
        int inserted = catalogMapper.insertFeedback(input.slug(), input.kind(), input.message().strip());
        if (inserted == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "案例不存在");
    }

    record Feedback(@NotBlank @Pattern(regexp = "[a-z0-9-]{1,120}") String slug,
                    @NotBlank @Pattern(regexp = "INCORRECT|RIGHTS|OTHER") String kind,
                    @NotBlank @Size(max = 1200) String message) {}
}
