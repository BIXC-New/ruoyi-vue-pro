package cn.iocoder.yudao.module.trade.dal.mysql.order;

import lombok.Data;
import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
@InterceptorIgnore(tenantLine = "true")
public interface TradeCheckoutClaimMapper {

    @Insert("""
            INSERT INTO trade_order_create_request (tenant_id, user_id, client_request_id, fingerprint)
            VALUES (#{tenantId}, #{userId}, #{key}, #{fingerprint})
            ON DUPLICATE KEY UPDATE client_request_id = trade_order_create_request.client_request_id
            """)
    void claim(@Param("tenantId") long tenantId, @Param("userId") long userId, @Param("key") String key,
               @Param("fingerprint") String fingerprint);

    @Select("""
            SELECT fingerprint, order_id AS orderId, pay_order_id AS payOrderId
            FROM trade_order_create_request
            WHERE tenant_id = #{tenantId} AND user_id = #{userId} AND client_request_id = #{key}
            FOR UPDATE
            """)
    Claim lock(@Param("tenantId") long tenantId, @Param("userId") long userId, @Param("key") String key);

    @Update("""
            UPDATE trade_order_create_request SET order_id = #{orderId}, pay_order_id = #{payOrderId}
            WHERE tenant_id = #{tenantId} AND user_id = #{userId} AND client_request_id = #{key}
              AND order_id IS NULL
            """)
    int complete(@Param("tenantId") long tenantId, @Param("userId") long userId, @Param("key") String key,
                 @Param("orderId") long orderId, @Param("payOrderId") Long payOrderId);

    @Data
    class Claim {
        private String fingerprint;
        private Long orderId;
        private Long payOrderId;

        @Override
        public String toString() {
            return "CheckoutClaim";
        }
    }
}
