package cn.iocoder.yudao.module.trade.dal.mysql.aftersale;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 售后图片凭证 Mapper。所有读写限定租户；会员查询另校验订单和凭证归属。
 */
@Repository
@RequiredArgsConstructor
public class AfterSaleEvidenceMapper {

    private final JdbcTemplate jdbcTemplate;

    public List<Long> selectOwnedOrderItems(long tenantId, long userId, long orderItemId) {
        return jdbcTemplate.queryForList("""
                SELECT i.id FROM trade_order_item i JOIN trade_order o
                ON o.id=i.order_id AND o.tenant_id=i.tenant_id AND o.user_id=i.user_id
                WHERE i.id=? AND i.tenant_id=? AND i.user_id=? AND i.deleted=0 AND o.deleted=0
                """, Long.class, orderItemId, tenantId, userId);
    }

    public List<Long> lockActiveMembers(long tenantId, long userId) {
        return jdbcTemplate.queryForList("""
                SELECT id FROM member_user WHERE tenant_id=? AND id=? AND status=0 AND deleted=0 FOR UPDATE
                """, Long.class, tenantId, userId);
    }

    public int deleteExpiredDrafts(long tenantId, LocalDateTime now) {
        return jdbcTemplate.update("""
                DELETE FROM trade_after_sale_evidence
                WHERE tenant_id=? AND after_sale_id IS NULL AND expires_at<=? LIMIT 50
                """, tenantId, Timestamp.valueOf(now));
    }

    public int countDrafts(long tenantId, long userId, LocalDateTime now) {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM trade_after_sale_evidence
                WHERE tenant_id=? AND user_id=? AND after_sale_id IS NULL AND expires_at>?
                """, Integer.class, tenantId, userId, Timestamp.valueOf(now));
    }

    public void insertDraft(long tenantId, long userId, long orderItemId, String ref, String mediaType, byte[] content,
                            LocalDateTime expiresAt) {
        jdbcTemplate.update("""
                INSERT INTO trade_after_sale_evidence
                (attachment_ref, tenant_id, user_id, order_item_id, media_type, content, expires_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, ref, tenantId, userId, orderItemId, mediaType, content, Timestamp.valueOf(expiresAt));
    }

    public int bindDraft(long tenantId, long userId, long orderItemId, long afterSaleId, String ref) {
        return jdbcTemplate.update("""
                UPDATE trade_after_sale_evidence SET after_sale_id=?, expires_at=NULL
                WHERE attachment_ref=? AND tenant_id=? AND user_id=? AND order_item_id=?
                AND after_sale_id IS NULL AND expires_at>CURRENT_TIMESTAMP
                """, afterSaleId, ref, tenantId, userId, orderItemId);
    }

    public List<StoredImage> selectContent(long tenantId, long afterSaleId, String ref, Long memberId) {
        return jdbcTemplate.query("""
                SELECT e.media_type,e.content FROM trade_after_sale_evidence e JOIN trade_after_sale a
                ON a.id=e.after_sale_id AND a.tenant_id=e.tenant_id AND a.order_item_id=e.order_item_id
                  AND a.user_id=e.user_id AND a.deleted=0
                WHERE e.attachment_ref=? AND e.tenant_id=? AND e.after_sale_id=?
                AND (? IS NULL OR a.user_id=?)
                """,
                (rs, n) -> new StoredImage(rs.getString(1), rs.getBytes(2)), ref, tenantId, afterSaleId, memberId, memberId);
    }

    public record StoredImage(String type, byte[] content) {
    }

}
