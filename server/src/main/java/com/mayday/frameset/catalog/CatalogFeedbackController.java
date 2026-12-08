package com.mayday.frameset.catalog;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import com.mayday.frameset.LocalTestMode;

/**
 * 前台公开图库问题与版权反馈提交接口。
 */
@RestController
class CatalogFeedbackController {
    private final CatalogMapper catalogMapper;
    private final boolean includeTest;

    CatalogFeedbackController(CatalogMapper catalogMapper, LocalTestMode testMode) {
        this.catalogMapper = catalogMapper;
        this.includeTest = testMode.enabled();
    }

    @PostMapping("/api/v1/feedback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void submit(@RequestBody @Valid Feedback input) {
        int inserted = catalogMapper.insertFeedback(input.slug(), input.kind(), input.message().strip(), includeTest);
        if (inserted == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "案例不存在");
    }

    record Feedback(@NotBlank @Pattern(regexp = "[a-z0-9-]{1,120}") String slug,
                    @NotBlank @Pattern(regexp = "INCORRECT|RIGHTS|OTHER") String kind,
                    @NotBlank @Size(max = 1200) String message) {}
}
