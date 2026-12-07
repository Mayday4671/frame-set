package com.mayday.frameset.admin;

import java.time.LocalDate;
import java.util.List;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
interface AdminMapper {

    @Select("""
            SELECT username, password_hash, enabled
            FROM admin_user
            WHERE username = #{username}
            """)
    Account findAccount(@Param("username") String username);

    @Insert("""
            INSERT INTO admin_user (username, password_hash)
            VALUES (#{username}, #{passwordHash})
            ON DUPLICATE KEY UPDATE id = id
            """)
    void createAccount(@Param("username") String username, @Param("passwordHash") String passwordHash);

    @Select("""
            SELECT COUNT(*) AS total_cases,
                   COUNT(CASE WHEN prompt_only THEN 1 END) AS prompt_only_cases,
                   COUNT(CASE WHEN status = 'PUBLISHED' THEN 1 END) AS published_cases,
                   COUNT(CASE WHEN status = 'DRAFT' THEN 1 END) AS draft_cases,
                   COUNT(CASE WHEN status = 'PENDING_REVIEW' THEN 1 END) AS pending_cases,
                   COUNT(CASE WHEN NOT prompt_only AND status = 'PUBLISHED' THEN 1 END) AS illustrated_published_cases,
                   COUNT(CASE WHEN NOT prompt_only AND status = 'DRAFT' THEN 1 END) AS illustrated_draft_cases,
                   COUNT(CASE WHEN NOT prompt_only AND status = 'PENDING_REVIEW' THEN 1 END) AS illustrated_pending_cases,
                   (SELECT COUNT(*) FROM feedback WHERE status = 'OPEN') AS open_feedback,
                   (SELECT COUNT(*) FROM feedback WHERE status = 'RESOLVED') AS resolved_feedback
            FROM prompt_case
            """)
    Counts countCases();

    @Select("""
            WITH RECURSIVE days (counted_on) AS (
                SELECT CURRENT_DATE - INTERVAL 29 DAY
                UNION ALL
                SELECT counted_on + INTERVAL 1 DAY FROM days WHERE counted_on < CURRENT_DATE
            )
            SELECT d.counted_on AS date, COALESCE(SUM(b.imported_cases), 0) AS count
            FROM days d LEFT JOIN import_batch b ON b.complete = TRUE
                AND b.created_at >= d.counted_on AND b.created_at < d.counted_on + INTERVAL 1 DAY
            GROUP BY d.counted_on ORDER BY d.counted_on
            """)
    List<ImportDay> importTrend();

    record Account(String username, String passwordHash, boolean enabled) {
    }

    record Counts(long totalCases, long promptOnlyCases, long publishedCases, long draftCases, long pendingCases,
                  long illustratedPublishedCases, long illustratedDraftCases, long illustratedPendingCases,
                  long openFeedback, long resolvedFeedback) {
    }

    record ImportDay(LocalDate date, long count) {}
}
