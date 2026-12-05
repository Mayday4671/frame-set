package com.mayday.frameset.catalog;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import com.mayday.frameset.LocalTestMode;

@RestController
class CatalogFeedbackController {
    private final JdbcTemplate db;
    private final boolean includeTest;

    CatalogFeedbackController(JdbcTemplate db, LocalTestMode testMode) {
        this.db = db;
        this.includeTest = testMode.enabled();
    }

    @PostMapping("/api/v1/feedback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void submit(@RequestBody @Valid Feedback input) {
        int inserted = db.update("""
                INSERT INTO feedback (case_id, kind, message)
                SELECT id, ?, ? FROM prompt_case WHERE slug = ? AND status = 'PUBLISHED' AND (test_only = FALSE OR ?)
                """, input.kind(), input.message().strip(), input.slug(), includeTest);
        if (inserted == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "案例不存在");
    }

    record Feedback(@NotBlank @Pattern(regexp = "[a-z0-9-]{1,120}") String slug,
                    @NotBlank @Pattern(regexp = "INCORRECT|RIGHTS|OTHER") String kind,
                    @NotBlank @Size(max = 1200) String message) {}
}
