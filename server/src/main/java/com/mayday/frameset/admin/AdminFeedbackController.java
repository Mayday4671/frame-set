package com.mayday.frameset.admin;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/feedback")
class AdminFeedbackController {
    private static final String SEARCH = """
            FROM feedback f JOIN prompt_case c ON c.id = f.case_id
            WHERE (? = '' OR CAST(f.id AS CHAR) = ? OR LOCATE(?, c.title) > 0 OR LOCATE(?, f.message) > 0)
            """;
    private final JdbcTemplate db;

    AdminFeedbackController(JdbcTemplate db) {
        this.db = db;
    }

    @GetMapping(params = "!page")
    List<Feedback> list(@RequestParam(defaultValue = "OPEN") @Pattern(regexp = "OPEN|RESOLVED") String status) {
        return db.query("""
                SELECT f.id, f.case_id, c.title, f.kind, f.message, f.status, f.created_at, f.resolved_by
                FROM feedback f JOIN prompt_case c ON c.id = f.case_id
                WHERE f.status = ? ORDER BY f.id DESC LIMIT 100
                """, new DataClassRowMapper<>(Feedback.class), status);
    }

    @GetMapping(params = "page")
    @Transactional(readOnly = true)
    FeedbackPage page(@RequestParam @Min(1) int page,
                      @RequestParam(defaultValue = "10") @Min(1) @Max(50) int pageSize,
                      @RequestParam(defaultValue = "ALL") @Pattern(regexp = "ALL|OPEN|RESOLVED") String status,
                      @RequestParam(defaultValue = "") @Size(max = 200) String q) {
        String search = q.strip();
        String id = search.startsWith("#") ? search.substring(1) : search;
        Counts counts = db.queryForObject("""
                SELECT COUNT(CASE WHEN f.status = 'OPEN' THEN 1 END) AS open_count,
                       COUNT(CASE WHEN f.status = 'RESOLVED' THEN 1 END) AS resolved_count
                """ + SEARCH, new DataClassRowMapper<>(Counts.class), search, id, search, search);
        long total = switch (status) {
            case "OPEN" -> counts.openCount();
            case "RESOLVED" -> counts.resolvedCount();
            default -> counts.openCount() + counts.resolvedCount();
        };
        int current = AdminPage.clamp(page, pageSize, total);
        if (total == 0) return new FeedbackPage(List.of(), current, pageSize, 0, counts.openCount(), counts.resolvedCount());
        List<FeedbackDetail> items = db.query("""
                SELECT f.id, f.case_id, c.title, f.kind, f.message, f.status, f.created_at, f.resolved_by, f.resolved_at
                """ + SEARCH + """
                AND (? = 'ALL' OR f.status = ?) ORDER BY f.id DESC LIMIT ? OFFSET ?
                """, new DataClassRowMapper<>(FeedbackDetail.class), search, id, search, search, status, status,
                pageSize, AdminPage.offset(current, pageSize));
        return new FeedbackPage(items, current, pageSize, total, counts.openCount(), counts.resolvedCount());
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
    record FeedbackDetail(long id, long caseId, String title, String kind, String message, String status,
                          LocalDateTime createdAt, String resolvedBy, LocalDateTime resolvedAt) {}
    record Counts(long openCount, long resolvedCount) {}
    record FeedbackPage(List<FeedbackDetail> items, int page, int pageSize, long total, long openCount,
                        long resolvedCount) {}
}
