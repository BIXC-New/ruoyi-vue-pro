package cn.iocoder.yudao.module.pay.dal.mysql.order;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 微信支付渠道所绑定商城应用的租户范围查询 Mapper。
 */
@Repository
@RequiredArgsConstructor
public class MallWechatAppMapper {

    private final JdbcTemplate jdbcTemplate;

    public List<String> selectMiniAppIds(long tenantId, long storefrontId) {
        return jdbcTemplate.queryForList("SELECT mini_app_id FROM promotion_mall_app WHERE tenant_id=? AND id=?",
                String.class, tenantId, storefrontId);
    }

}
