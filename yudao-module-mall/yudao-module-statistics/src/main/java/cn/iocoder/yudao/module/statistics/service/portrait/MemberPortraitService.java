package cn.iocoder.yudao.module.statistics.service.portrait;

import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.statistics.dal.mysql.portrait.MemberPortraitMapper;
import cn.iocoder.yudao.module.statistics.service.portrait.PortraitModels.*;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder.getRequiredTenantId;
import static cn.iocoder.yudao.module.member.enums.ErrorCodeConstants.USER_NOT_EXISTS;

@Service
@Transactional(readOnly = true)
public class MemberPortraitService {

    private final MemberPortraitMapper mapper;
    private final String appKey;
    private final ZoneId zone;

    public MemberPortraitService(MemberPortraitMapper mapper,
                                 @Value("${yudao.trade.order.pay-app-key:mall}") String appKey,
                                 @Value("${yudao.statistics.zone-id:Asia/Shanghai}") String zone) {
        this.mapper = mapper;
        this.appKey = appKey;
        this.zone = ZoneId.of(zone);
    }

    private Query query(Long userId, Segment segment) {
        LocalDateTime now = LocalDateTime.now(zone);
        return new Query(getRequiredTenantId(), appKey, now, now.minusDays(30), now.minusDays(90),
                userId, segment == null ? null : segment.name());
    }

    public Overview overview() {
        Query q = query(null, null);
        var counts = new EnumMap<Segment, Long>(Segment.class);
        mapper.groups(q).forEach(group -> counts.put(group.getSegment(), group.getCount()));
        List<Group> groups = Arrays.stream(Segment.values()).map(segment -> {
            Group group = new Group();
            group.setSegment(segment);
            group.setCount(counts.getOrDefault(segment, 0L));
            return group;
        }).toList();
        return new Overview(q.asOf(), groups.stream().mapToLong(Group::getCount).sum(), groups);
    }

    public PageResult<Row> page(int pageNo, int pageSize, Segment segment, Long userId) {
        Query q = query(userId, segment);
        long total = mapper.count(q);
        long offset = ((long) pageNo - 1) * pageSize;
        return offset >= total ? PageResult.empty(total) : new PageResult<>(mapper.page(q, offset, pageSize), total);
    }

    public Detail get(long userId) {
        Query q = query(userId, null);
        List<Row> rows = mapper.page(q, 0, 1);
        if (rows.isEmpty()) {
            throw exception(USER_NOT_EXISTS);
        }
        Detail detail = mapper.profile(q);
        if (detail == null) {
            throw exception(USER_NOT_EXISTS);
        }
        BeanUtils.copyProperties(rows.get(0), detail);
        detail.setRecentOrders(mapper.recent(q));
        return detail;
    }
}
