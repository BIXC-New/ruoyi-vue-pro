package cn.iocoder.yudao.module.trade.service.aftersale;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.*;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.*;

/** 独立存储，不注册公开文件。JDBC 不经过 MyBatis 租户插件，所有读写显式限定租户。 */
@Service
@RequiredArgsConstructor
public class AfterSaleEvidenceService {
    private static final Pattern REF = Pattern.compile("evidence:[a-f0-9]{32}");
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public record Attachment(String attachmentRef) {}
    record Image(String type, byte[] content) {}

    private static long tenant(UserTypeEnum type, Long expectedUser) {
        var login = SecurityFrameworkUtils.getLoginUser();
        Long tenant = TenantContextHolder.getTenantId();
        if (tenant == null || TenantContextHolder.isIgnore() || login == null || login.getId() == null
                || !type.getValue().equals(login.getUserType()) || !tenant.equals(login.getTenantId())
                || (expectedUser != null && !expectedUser.equals(login.getId()))) {
            throw exception(FORBIDDEN);
        }
        return tenant;
    }

    public Attachment upload(long orderItemId, MultipartFile file) {
        long tenant = tenant(UserTypeEnum.MEMBER, null);
        long user = SecurityFrameworkUtils.getLoginUserId();
        if (jdbc.queryForList("""
                SELECT i.id FROM trade_order_item i JOIN trade_order o
                ON o.id=i.order_id AND o.tenant_id=i.tenant_id AND o.user_id=i.user_id
                WHERE i.id=? AND i.tenant_id=? AND i.user_id=? AND i.deleted=0 AND o.deleted=0
                """, Long.class, orderItemId, tenant, user).isEmpty()) {
            throw exception(ORDER_ITEM_NOT_FOUND);
        }
        Image image = normalize(file);
        return transaction.execute(tx -> {
            // 同一账号不同订单项并发上传也不能突破限额。先锁账号再统计。
            if (jdbc.queryForList("""
                    SELECT id FROM member_user WHERE tenant_id=? AND id=? AND status=0 AND deleted=0 FOR UPDATE
                    """, Long.class, tenant, user).isEmpty()) {
                throw exception(FORBIDDEN);
            }
            var now = LocalDateTime.now();
            jdbc.update("""
                    DELETE FROM trade_after_sale_evidence
                    WHERE tenant_id=? AND after_sale_id IS NULL AND expires_at<=? LIMIT 50
                    """, tenant, Timestamp.valueOf(now));
            int drafts = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM trade_after_sale_evidence
                    WHERE tenant_id=? AND user_id=? AND after_sale_id IS NULL AND expires_at>?
                    """, Integer.class, tenant, user, Timestamp.valueOf(now));
            if (drafts >= 18) {
                throw invalidParamException("未提交的售后图片过多，请稍后再试");
            }
            String ref = "evidence:" + UUID.randomUUID().toString().replace("-", "");
            jdbc.update("""
                    INSERT INTO trade_after_sale_evidence
                    (attachment_ref, tenant_id, user_id, order_item_id, media_type, content, expires_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, ref, tenant, user, orderItemId, image.type(), image.content(), Timestamp.valueOf(now.plusHours(24)));
            return new Attachment(ref);
        });
    }

    // 不信任文件名或 Content-Type。先检查像素数，再解码并重新编码，移除原始元数据及尾随内容。
    static Image normalize(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() > MAX_BYTES) {
            throw invalidParamException("凭证图片不能超过 5 MB 且不能为空");
        }
        try (var stream = file.getInputStream(); var input = new MemoryCacheImageInputStream(stream)) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException();
            var reader = readers.next();
            try {
                String format = reader.getFormatName();
                boolean jpeg = "JPEG".equalsIgnoreCase(format);
                if (!jpeg && !"PNG".equalsIgnoreCase(format)) throw new IOException();
                reader.setInput(input, true, true);
                int w = reader.getWidth(0), h = reader.getHeight(0);
                if (w < 1 || h < 1 || w > 8192 || h > 8192 || (long) w * h > 13_000_000) throw new IOException();
                var out = new ByteArrayOutputStream();
                if (!ImageIO.write(reader.read(0), format, out) || out.size() > MAX_BYTES) throw new IOException();
                return new Image(jpeg ? "image/jpeg" : "image/png", out.toByteArray());
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException invalid) {
            throw invalidParamException("请上传有效的 JPG 或 PNG 图片");
        }
    }

    static void validate(List<String> refs) {
        if (refs == null) return;
        if (refs.size() > 9 || refs.stream().anyMatch(ref -> ref == null || !REF.matcher(ref).matches())
                || new HashSet<>(refs).size() != refs.size()) {
            throw invalidParamException("请提交至多 9 张已上传的售后图片");
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void bind(long user, long item, long sale, List<String> refs) {
        validate(refs);
        long tenant = tenant(UserTypeEnum.MEMBER, user);
        for (String ref : refs) {
            int updated = jdbc.update("""
                    UPDATE trade_after_sale_evidence SET after_sale_id=?, expires_at=NULL
                    WHERE attachment_ref=? AND tenant_id=? AND user_id=? AND order_item_id=?
                    AND after_sale_id IS NULL AND expires_at>CURRENT_TIMESTAMP
                    """, sale, ref, tenant, user, item);
            if (updated != 1) throw invalidParamException("售后凭证不存在或已失效，请重新上传");
        }
    }

    public ResponseEntity<byte[]> memberContent(long sale, String ref) {
        long tenant = tenant(UserTypeEnum.MEMBER, null);
        return content(tenant, sale, ref, SecurityFrameworkUtils.getLoginUserId());
    }

    public ResponseEntity<byte[]> adminContent(long sale, String ref) {
        return content(tenant(UserTypeEnum.ADMIN, null), sale, ref, null);
    }

    private ResponseEntity<byte[]> content(long tenant, long sale, String ref, Long member) {
        if (ref == null || !REF.matcher(ref).matches()) throw exception(AFTER_SALE_NOT_FOUND);
        var images = jdbc.query("""
                SELECT e.media_type,e.content FROM trade_after_sale_evidence e JOIN trade_after_sale a
                ON a.id=e.after_sale_id AND a.tenant_id=e.tenant_id AND a.order_item_id=e.order_item_id
                  AND a.user_id=e.user_id AND a.deleted=0
                WHERE e.attachment_ref=? AND e.tenant_id=? AND e.after_sale_id=?
                AND (? IS NULL OR a.user_id=?)
                """, (rs, i) -> new Image(rs.getString(1), rs.getBytes(2)), ref, tenant, sale, member, member);
        if (images.isEmpty()) throw exception(AFTER_SALE_NOT_FOUND);
        Image image = images.get(0);
        if (!"image/jpeg".equals(image.type()) && !"image/png".equals(image.type())) throw exception(AFTER_SALE_NOT_FOUND);
        return ResponseEntity.ok().header("Cache-Control", "private, no-store")
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Type", image.type()).body(image.content());
    }
}
