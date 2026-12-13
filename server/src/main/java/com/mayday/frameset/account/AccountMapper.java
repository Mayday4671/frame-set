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

    List<String> favorites(@Param("id") long id);

    int saveFavorites(@Param("id") long id, @Param("slugs") List<String> slugs);

    boolean hasFavorite(@Param("id") long id, @Param("slug") String slug);

    void removeFavorite(@Param("id") long id, @Param("slug") String slug);

    /** 查询用户收藏的全部参考素材（按收藏时间倒序） */
    List<ReferenceFavoriteRow> referenceFavorites(@Param("id") long id);

    /** 幂等保存或更新单条参考素材收藏（仅对已发布素材生效） */
    int saveReferenceFavorite(@Param("id") long id, @Param("itemId") long itemId, @Param("imageUrl") String imageUrl);

    /** 批量幂等合并参考素材收藏（单条 SQL 消除 N+1，仅对已发布素材生效） */
    int saveReferenceFavoritesBatch(@Param("id") long id, @Param("items") List<ReferenceFavoriteInput> items);

    /** 判断用户是否已收藏指定参考素材 */
    boolean hasReferenceFavorite(@Param("id") long id, @Param("itemId") long itemId);

    /** 取消收藏指定参考素材 */
    void removeReferenceFavorite(@Param("id") long id, @Param("itemId") long itemId);

    /** 清空用户全部或指定参考图库下的参考素材收藏 */
    void clearReferenceFavorites(@Param("id") long id, @Param("library") String library);

    /** 查询指定参考素材所属图库（仅当素材已发布时返回） */
    String findPublishedReferenceLibrary(@Param("itemId") long itemId);

    /** 批量查询多个参考素材 ID 的已发布图库归属（消除合并角色组合时的 N+1 查询） */
    List<PublishedReferenceLibrary> findPublishedReferenceLibraries(@Param("ids") List<Long> ids);

    /** 查询用户收藏的角色合成组合列表（按更新时间倒序，上限 100 条） */
    List<RecipeRow> listRecipes(@Param("id") long id);

    /** 对指定用户行加悲观写锁，串行化单用户角色组合的并发写入与上限校验 */
    Long lockUserForUpdate(@Param("id") long id);

    long countUsers(@Param("enabled") Boolean enabled, @Param("login") String login, @Param("q") String q);

    List<UserRow> listUsers(@Param("enabled") Boolean enabled, @Param("login") String login, @Param("q") String q,
                            @Param("limit") int limit, @Param("offset") long offset);

    void setEnabled(@Param("id") long id, @Param("enabled") boolean enabled);

    /** 用于验证登录及会话版本的账号记录，含认证字段。 */
    record Account(long id, String email, String passwordHash, String googleSubject, boolean enabled, int sessionVersion,
                   String displayName, String bio, boolean uploadedAvatar, long avatarVersion, String googleAvatarUrl,
                   boolean showGoogleAvatar) {}

    /** 后台用户列表投影，排除密码摘要。 */
    record UserRow(long id, String email, String displayName, boolean enabled, boolean passwordLogin, boolean googleLogin,
                   LocalDateTime createdAt, long favoriteCount) {}

    /** 已收藏的参考素材及选图记录。 */
    record ReferenceFavoriteRow(long itemId, String library, String imageUrl, LocalDateTime savedAt) {}

    /** 写入收藏时绑定的参考素材与图片。 */
    record ReferenceFavoriteInput(long itemId, String imageUrl) {}

    /** 可被收藏的已发布素材及所属图库。 */
    record PublishedReferenceLibrary(long id, String library) {}

    /** 持久化的角色配方记录。 */
    record RecipeRow(long id, String name, Long portraitItemId, String portraitImageUrl,
                     Long costumeItemId, String costumeImageUrl, Long poseItemId, String poseImageUrl,
                     String styleKey, String customPrompt, LocalDateTime createdAt, LocalDateTime updatedAt) {}
}
