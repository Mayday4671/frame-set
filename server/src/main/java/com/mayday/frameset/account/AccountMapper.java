package com.mayday.frameset.account;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface AccountMapper {
    String ACCOUNT = """
            SELECT id, email, password_hash, google_subject, enabled, session_version, display_name, bio,
                avatar_bytes IS NOT NULL AS uploaded_avatar, avatar_version, google_avatar_url, show_google_avatar
            FROM site_user
            """;
    String USER_FILTERS = """
            FROM site_user u
            <where>
                <if test="enabled != null">AND u.enabled = #{enabled}</if>
                <if test="login == 'PASSWORD'">AND u.password_hash IS NOT NULL</if>
                <if test="login == 'GOOGLE'">AND u.google_subject IS NOT NULL</if>
                <if test="!q.isEmpty()">AND (LOCATE(#{q}, u.email) > 0 OR LOCATE(#{q}, u.display_name) > 0)</if>
            </where>
            """;

    @Select(ACCOUNT + "WHERE id = #{id}")
    Account findById(long id);

    @Select(ACCOUNT + "WHERE email = #{email}")
    Account findByEmail(String email);

    @Select(ACCOUNT + "WHERE google_subject = #{subject}")
    Account findByGoogleSubject(String subject);

    @Insert("INSERT INTO site_user (email, password_hash) VALUES (#{email}, #{hash})")
    void register(@Param("email") String email, @Param("hash") String hash);

    @Insert("INSERT INTO site_user (email, google_subject) VALUES (#{email}, #{subject})")
    void registerGoogle(@Param("email") String email, @Param("subject") String subject);

    @Update("UPDATE site_user SET google_subject = #{subject} WHERE id = #{id} AND google_subject IS NULL AND enabled")
    int linkGoogle(@Param("id") long id, @Param("subject") String subject);

    @Update("""
            UPDATE site_user SET display_name = COALESCE(display_name, #{name,jdbcType=VARCHAR}),
                google_avatar_url = COALESCE(#{avatar,jdbcType=VARCHAR}, google_avatar_url)
            WHERE id = #{id} AND google_subject = #{subject} AND enabled
            """)
    void updateGoogleProfile(@Param("id") long id, @Param("subject") String subject,
                             @Param("name") String name, @Param("avatar") String avatar);

    @Update("""
            <script>
            UPDATE site_user SET display_name = #{name}, bio = #{bio}
            <if test="replaceAvatar">
                , avatar_bytes = #{avatar,jdbcType=BLOB}, avatar_version = avatar_version + 1, show_google_avatar = FALSE
            </if>
            WHERE id = #{id} AND session_version = #{version} AND enabled
            </script>
            """)
    void updateProfile(@Param("id") long id, @Param("version") int version, @Param("name") String name,
                       @Param("bio") String bio, @Param("replaceAvatar") boolean replaceAvatar, @Param("avatar") byte[] avatar);

    @Select("SELECT avatar_bytes FROM site_user WHERE id = #{id} AND session_version = #{version} AND enabled")
    Avatar findAvatar(@Param("id") long id, @Param("version") int version);

    @Select("""
            SELECT c.slug FROM site_user_favorite f JOIN prompt_case c ON c.id = f.case_id
            WHERE f.user_id = #{id} AND (#{includeTest} OR NOT c.test_only)
            ORDER BY f.saved_at DESC, f.case_id DESC
            """)
    List<String> favorites(@Param("id") long id, @Param("includeTest") boolean includeTest);

    @Insert("""
            <script>
            INSERT INTO site_user_favorite (user_id, case_id)
            SELECT #{id}, c.id FROM prompt_case c
            WHERE c.slug IN
            <foreach collection="slugs" item="slug" open="(" separator="," close=")">#{slug}</foreach>
                AND c.status = 'PUBLISHED' AND (#{includeTest} OR NOT c.test_only)
            ON DUPLICATE KEY UPDATE saved_at = site_user_favorite.saved_at
            </script>
            """)
    int saveFavorites(@Param("id") long id, @Param("slugs") List<String> slugs, @Param("includeTest") boolean includeTest);

    @Select("""
            SELECT EXISTS(SELECT 1 FROM site_user_favorite f JOIN prompt_case c ON c.id = f.case_id
            WHERE f.user_id = #{id} AND c.slug = #{slug} AND (#{includeTest} OR NOT c.test_only))
            """)
    boolean hasFavorite(@Param("id") long id, @Param("slug") String slug, @Param("includeTest") boolean includeTest);

    @Delete("""
            DELETE FROM site_user_favorite WHERE user_id = #{id}
            AND case_id = (SELECT id FROM prompt_case WHERE slug = #{slug})
            """)
    void removeFavorite(@Param("id") long id, @Param("slug") String slug);

    @Delete("DELETE FROM site_user_favorite WHERE user_id = #{id}")
    void clearFavorites(long id);

    @Select("<script>SELECT COUNT(*) " + USER_FILTERS + "</script>")
    long countUsers(@Param("enabled") Boolean enabled, @Param("login") String login, @Param("q") String q);

    @Select("""
            <script>
            SELECT u.id, u.email, u.display_name, u.enabled, u.password_hash IS NOT NULL AS password_login,
                u.google_subject IS NOT NULL AS google_login, u.created_at,
                (SELECT COUNT(*) FROM site_user_favorite f WHERE f.user_id = u.id) AS favorite_count
            """ + USER_FILTERS + """
            ORDER BY u.id DESC LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<UserRow> listUsers(@Param("enabled") Boolean enabled, @Param("login") String login, @Param("q") String q,
                            @Param("limit") int limit, @Param("offset") long offset);

    @Update("""
            UPDATE site_user SET enabled = #{enabled}, session_version = session_version + 1
            WHERE id = #{id} AND enabled != #{enabled}
            """)
    void setEnabled(@Param("id") long id, @Param("enabled") boolean enabled);

    record Account(long id, String email, String passwordHash, String googleSubject, boolean enabled, int sessionVersion,
                   String displayName, String bio, boolean uploadedAvatar, long avatarVersion, String googleAvatarUrl,
                   boolean showGoogleAvatar) {}
    record Avatar(byte[] avatarBytes) {}
    record UserRow(long id, String email, String displayName, boolean enabled, boolean passwordLogin, boolean googleLogin,
                   LocalDateTime createdAt, long favoriteCount) {}
}
