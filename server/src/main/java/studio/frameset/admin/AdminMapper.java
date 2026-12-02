package studio.frameset.admin;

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
                   COUNT(CASE WHEN status = 'PUBLISHED' THEN 1 END) AS published_cases,
                   COUNT(CASE WHEN status = 'DRAFT' THEN 1 END) AS draft_cases,
                   COUNT(CASE WHEN status = 'PENDING_REVIEW' THEN 1 END) AS pending_cases
            FROM prompt_case
            """)
    Counts countCases();

    record Account(String username, String passwordHash, boolean enabled) {
    }

    record Counts(long totalCases, long publishedCases, long draftCases, long pendingCases) {
    }
}
