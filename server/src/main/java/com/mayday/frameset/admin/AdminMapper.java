package com.mayday.frameset.admin;

import java.time.LocalDate;
import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mayday.frameset.entity.AdminUserEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 管理员账号与工作台统计 Mapper。
 * 单表账号查询直接使用 MyBatis-Plus LambdaQueryWrapper，聚合统计与递归趋势查询位于 AdminMapper.xml。
 */
@Mapper
interface AdminMapper extends BaseMapper<AdminUserEntity> {

    default Account findAccount(String username) {
        var user = selectOne(Wrappers.<AdminUserEntity>lambdaQuery()
                .select(AdminUserEntity::getUsername, AdminUserEntity::getPasswordHash, AdminUserEntity::getEnabled)
                .eq(AdminUserEntity::getUsername, username));
        return user == null ? null : new Account(user.getUsername(), user.getPasswordHash(), Boolean.TRUE.equals(user.getEnabled()));
    }

    void createAccount(@Param("username") String username, @Param("passwordHash") String passwordHash);

    Counts countCases();

    List<ImportDay> importTrend();

    /** 管理员认证所需的账号投影。 */
    record Account(String username, String passwordHash, boolean enabled) {
    }

    /** 工作台各业务模块的统计数量。 */
    record Counts(long totalCases, long promptOnlyCases, long publishedCases, long draftCases, long unpublishedCases,
                  long pendingCases, long illustratedPublishedCases, long illustratedDraftCases,
                  long illustratedUnpublishedCases, long illustratedPendingCases,
                  long openFeedback, long resolvedFeedback) {
    }

    /** 按日期汇总的导入数据。 */
    record ImportDay(LocalDate date, long count) {}
}
