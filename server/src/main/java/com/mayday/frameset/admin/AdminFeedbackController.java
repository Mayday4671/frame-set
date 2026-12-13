package com.mayday.frameset.admin;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * 后台问题反馈管理接口，负责按状态/关键词分页查询与标记处理完成。
 */
@RestController
@RequestMapping("/api/admin/feedback")
class AdminFeedbackController {
    private final AdminFeedbackMapper feedbackMapper;

    AdminFeedbackController(AdminFeedbackMapper feedbackMapper) {
        this.feedbackMapper = feedbackMapper;
    }

    /**
     * 按状态拉取最近 100 条反馈列表（非分页兼容接口）。
     */
    @GetMapping(params = "!page")
    List<Feedback> list(@RequestParam(defaultValue = "OPEN") @Pattern(regexp = "OPEN|RESOLVED") String status) {
        return feedbackMapper.listByStatus(status);
    }

    /**
     * 按状态与关键词（支持 {@code #ID}、案例标题、反馈正文）分页查询反馈并附带待处理/已处理计数。
     */
    @GetMapping(params = "page")
    @Transactional(readOnly = true)
    FeedbackPage page(@RequestParam @Min(1) int page,
                      @RequestParam(defaultValue = "10") @Min(1) @Max(50) int pageSize,
                      @RequestParam(defaultValue = "ALL") @Pattern(regexp = "ALL|OPEN|RESOLVED") String status,
                      @RequestParam(defaultValue = "") @Size(max = 200) String q) {
        String search = q.strip();
        String id = search.startsWith("#") ? search.substring(1) : search;
        Counts counts = feedbackMapper.countBySearch(search, id);
        long total = switch (status) {
            case "OPEN" -> counts.openCount();
            case "RESOLVED" -> counts.resolvedCount();
            default -> counts.openCount() + counts.resolvedCount();
        };
        int current = AdminPage.clamp(page, pageSize, total);
        if (total == 0) return new FeedbackPage(List.of(), current, pageSize, 0, counts.openCount(), counts.resolvedCount());
        List<FeedbackDetail> items = feedbackMapper.pageBySearch(search, id, status, pageSize,
                AdminPage.offset(current, pageSize));
        return new FeedbackPage(items, current, pageSize, total, counts.openCount(), counts.resolvedCount());
    }

    /**
     * 将待处理反馈标记为已解决并记录处理人与时间戳；若已处理或不存在返回 409。
     */
    @PostMapping("/{id}/resolve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resolve(@PathVariable @Min(1) long id, Principal operator) {
        if (feedbackMapper.resolve(id, operator.getName()) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "反馈已处理或不存在");
        }
    }

    /** 待处理反馈的列表摘要。 */
    record Feedback(long id, long caseId, String title, String kind, String message, String status,
                    LocalDateTime createdAt, String resolvedBy) {}
    /** 关联案例与处理状态的反馈详情。 */
    record FeedbackDetail(long id, long caseId, String title, String kind, String message, String status,
                          LocalDateTime createdAt, String resolvedBy, LocalDateTime resolvedAt) {}
    /** 按条件统计的反馈数量。 */
    record Counts(long openCount, long resolvedCount) {}
    /** 带状态统计的反馈分页结果。 */
    record FeedbackPage(List<FeedbackDetail> items, int page, int pageSize, long total, long openCount,
                        long resolvedCount) {}
}
