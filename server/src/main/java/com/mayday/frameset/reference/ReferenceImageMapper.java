package com.mayday.frameset.reference;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mayday.frameset.entity.ReferenceImageEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 参考素材图片表基础 Mapper。
 */
@Mapper
interface ReferenceImageMapper extends BaseMapper<ReferenceImageEntity> {
    @Select("""
            SELECT EXISTS(SELECT 1 FROM tbl_ref_image i JOIN tbl_ref_item r ON r.id = i.item_id
              WHERE i.item_id = #{id} AND i.url = #{url} AND (#{admin} OR r.published))
            """)
    boolean canRead(@Param("id") long id, @Param("url") String url, @Param("admin") boolean admin);
}
