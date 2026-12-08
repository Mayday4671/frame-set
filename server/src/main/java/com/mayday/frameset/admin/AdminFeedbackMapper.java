package com.mayday.frameset.admin;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mayday.frameset.entity.FeedbackEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 后台问题反馈查询与处理 Mapper，联表查询与数据库时间更新 SQL 位于 AdminFeedbackMapper.xml。
 */
@Mapper
interface AdminFeedbackMapper extends BaseMapper<FeedbackEntity> {

    List<AdminFeedbackController.Feedback> listByStatus(@Param("status") String status);

    AdminFeedbackController.Counts countBySearch(@Param("search") String search, @Param("id") String id);

    List<AdminFeedbackController.FeedbackDetail> pageBySearch(@Param("search") String search, @Param("id") String id,
                                                              @Param("status") String status, @Param("limit") int limit,
                                                              @Param("offset") long offset);

    int resolve(@Param("id") long id, @Param("resolvedBy") String resolvedBy);
}
