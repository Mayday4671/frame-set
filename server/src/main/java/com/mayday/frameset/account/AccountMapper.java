package com.mayday.frameset.account;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mayday.frameset.entity.SiteUserEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 站点用户与收藏查询 Mapper。
 * 单表基础读写复用 MyBatis-Plus {@link BaseMapper}，复杂联表、动态条件及原子更新 SQL 统一维护在 AccountMapper.xml。
 */
@Mapper
interface AccountMapper extends BaseMapper<SiteUserEntity> {

    Account findById(@Param("id") long id);

    Account findByEmail(@Param("email") String email);

    Account findByGoogleSubject(@Param("subject") String subject);

    void updateGoogleProfile(@Param("id") long id, @Param("subject") String subject,
                             @Param("name") String name, @Param("avatar") String avatar);

    void updateProfile(@Param("id") long id, @Param("version") int version, @Param("name") String name,
                       @Param("bio") String bio, @Param("replaceAvatar") boolean replaceAvatar, @Param("avatar") byte[] avatar);

    List<String> favorites(@Param("id") long id, @Param("includeTest") boolean includeTest);

    int saveFavorites(@Param("id") long id, @Param("slugs") List<String> slugs, @Param("includeTest") boolean includeTest);

    boolean hasFavorite(@Param("id") long id, @Param("slug") String slug, @Param("includeTest") boolean includeTest);

    void removeFavorite(@Param("id") long id, @Param("slug") String slug);

    long countUsers(@Param("enabled") Boolean enabled, @Param("login") String login, @Param("q") String q);

    List<UserRow> listUsers(@Param("enabled") Boolean enabled, @Param("login") String login, @Param("q") String q,
                            @Param("limit") int limit, @Param("offset") long offset);

    void setEnabled(@Param("id") long id, @Param("enabled") boolean enabled);

    record Account(long id, String email, String passwordHash, String googleSubject, boolean enabled, int sessionVersion,
                   String displayName, String bio, boolean uploadedAvatar, long avatarVersion, String googleAvatarUrl,
                   boolean showGoogleAvatar) {}

    record UserRow(long id, String email, String displayName, boolean enabled, boolean passwordLogin, boolean googleLogin,
                   LocalDateTime createdAt, long favoriteCount) {}
}
