package cn.iocoder.yudao.module.statistics.service.operation;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.statistics.dal.mysql.operation.OperationReportMapper;
import cn.iocoder.yudao.module.statistics.service.operation.OperationModels.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder.getRequiredTenantId;

@Service
@Transactional(readOnly = true)
public class OperationReportService {
    static final int EXPORT_LIMIT = 5000;
    private final OperationReportMapper mapper;
    private final String appKey;

    public OperationReportService(OperationReportMapper mapper,
                                  @Value("${yudao.trade.order.pay-app-key:mall}") String appKey) {
        this.mapper = mapper;
        this.appKey = appKey;
    }

    private Scope scope(LocalDate start, LocalDate end) {
        if (start == null || end == null || start.getYear() < 1000 || end.getYear() > 9999
                || end.isBefore(start) || ChronoUnit.DAYS.between(start, end) >= 90
                || end.equals(LocalDate.of(9999, 12, 31))) {
            throw new ServiceException(400, "请选择有效的起止日期，含首尾不超过 90 天");
        }
        return new Scope(getRequiredTenantId(), appKey, start.atStartOfDay(), end.plusDays(1).atStartOfDay());
    }

    public Summary summary(LocalDate start, LocalDate end) {
        Scope s = scope(start, end);
        Totals t = mapper.totals(s);
        Map<LocalDate, Day> days = mapper.daily(s).stream().collect(Collectors.toMap(Day::getDate, Function.identity()));
        List<Day> daily = start.datesUntil(end.plusDays(1)).map(date -> days.computeIfAbsent(date, d -> {
            Day day = new Day();
            day.setDate(d);
            return day;
        })).toList();
        return new Summary(t.getPaidOrderCount(), t.getPaidBuyerCount(), t.getPaidAmount(), t.getRefundCount(),
                t.getRefundAmount(), t.getNetAmount(), t.getUnattributedRefundAmount(), daily,
                mapper.terminals(s), mapper.channels(s));
    }

    public PageResult<Product> products(LocalDate start, LocalDate end, int pageNo, int pageSize) {
        Scope s = scope(start, end);
        if (pageNo < 1 || pageSize < 1 || pageSize > 200) {
            throw new ServiceException(400, "页码须为正数，每页 1 至 200 条");
        }
        long offset = (pageNo - 1L) * pageSize;
        long total = mapper.productCount(s);
        return new PageResult<>(offset >= total ? List.of() : mapper.products(s, offset, pageSize), total);
    }

    public List<Product> export(LocalDate start, LocalDate end) {
        List<Product> rows = mapper.products(scope(start, end), 0, EXPORT_LIMIT + 1);
        if (rows.size() > EXPORT_LIMIT) {
            throw new ServiceException(400, "导出不能超过 5000 个商品，请缩小日期范围");
        }
        return rows;
    }
}
