package studio.frameset.admin;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/feedback")
class AdminFeedbackController {
    private final JdbcTemplate db;

    AdminFeedbackController(JdbcTemplate db) {
        this.db = db;
    }

    @GetMapping
    List<Feedback> list(@RequestParam(defaultValue = "OPEN") @Pattern(regexp = "OPEN|RESOLVED") String status) {
        return db.query("""
                SELECT f.id, f.case_id, c.title, f.kind, f.message, f.status, f.created_at, f.resolved_by
                FROM feedback f JOIN prompt_case c ON c.id = f.case_id
                WHERE f.status = ? ORDER BY f.id DESC LIMIT 100
                """, new DataClassRowMapper<>(Feedback.class), status);
    }

    @PostMapping("/{id}/resolve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resolve(@PathVariable @Min(1) long id, Principal operator) {
        int changed = db.update("""
                UPDATE feedback SET status = 'RESOLVED', resolved_by = ?, resolved_at = CURRENT_TIMESTAMP(6)
                WHERE id = ? AND status = 'OPEN'
                """, operator.getName(), id);
        if (changed == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "反馈已处理或不存在");
    }

    record Feedback(long id, long caseId, String title, String kind, String message, String status,
                    LocalDateTime createdAt, String resolvedBy) {}
}
