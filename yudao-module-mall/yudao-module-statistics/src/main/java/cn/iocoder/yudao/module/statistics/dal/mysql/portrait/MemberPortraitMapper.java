package cn.iocoder.yudao.module.statistics.dal.mysql.portrait;

import cn.iocoder.yudao.module.statistics.service.portrait.PortraitModels.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface MemberPortraitMapper {

    List<Group> groups(@Param("q") Query query);

    long count(@Param("q") Query query);

    List<Row> page(@Param("q") Query query, @Param("offset") long offset, @Param("size") int size);

    Detail profile(@Param("q") Query query);

    List<RecentOrder> recent(@Param("q") Query query);
}
