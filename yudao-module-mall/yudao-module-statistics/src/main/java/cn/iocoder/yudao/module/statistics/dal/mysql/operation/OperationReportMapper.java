package cn.iocoder.yudao.module.statistics.dal.mysql.operation;

import cn.iocoder.yudao.module.statistics.service.operation.OperationModels.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OperationReportMapper {
    Totals totals(@Param("s") Scope scope);
    List<Day> daily(@Param("s") Scope scope);
    List<Breakdown> terminals(@Param("s") Scope scope);
    List<Breakdown> channels(@Param("s") Scope scope);
    Long productCount(@Param("s") Scope scope);
    List<Product> products(@Param("s") Scope scope, @Param("offset") long offset, @Param("limit") int limit);
}
