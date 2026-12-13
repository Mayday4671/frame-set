package com.mayday.frameset.catalog;

import com.mayday.frameset.setting.SystemSettings;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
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

    /**
     * 提交单件案例的问题或版权反馈（受全局反馈开关控制）。
     */
    @PostMapping("/api/v1/feedback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void submit(@RequestBody @Valid Feedback input) {
        if (!settings.feedbackEnabled()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "系统暂未开放问题反馈提交");
        }
        int inserted = catalogMapper.insertFeedback(input.slug(), input.kind(), input.message().strip());
        if (inserted == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "案例不存在");
    }

    /** 访客提交的作品问题及说明。 */
    record Feedback(@NotBlank @Pattern(regexp = "[a-z0-9-]{1,120}") String slug,
                    @NotBlank @Pattern(regexp = "INCORRECT|RIGHTS|OTHER") String kind,
                    @NotBlank @Size(max = 1200) String message) {}
}
