package cn.iocoder.yudao.module.member.dal.mysql.user;

import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface MemberAgeMapper {

    @Select("""
            SELECT id, birthday FROM member_user
            WHERE id = #{id} AND tenant_id = #{tenant} AND status = 0 AND deleted = 0
            """)
    MemberUserDO selectActive(@Param("id") Long id, @Param("tenant") Long tenant);

    @Update("""
            UPDATE member_user SET birthday = #{birthday}, sex = #{sex}, update_time = CURRENT_TIMESTAMP
            WHERE id = #{id} AND tenant_id = #{tenant} AND status = 0 AND deleted = 0 AND birthday IS NULL
            """)
    int complete(@Param("id") Long id, @Param("tenant") Long tenant,
                 @Param("birthday") LocalDateTime birthday, @Param("sex") Integer sex);
}
