package cn.iocoder.yudao.module.product.framework.source;

import java.time.Instant;
import java.util.List;

/**
 * 商城内部供应链契约。各能力独立实现，不规定第三方 HTTP 路径、签名或报文。
 * 账号仅传标识，由适配器在当前租户中加载凭证。未实现的能力不注册 Bean。
 */
public interface SupplyPlatform {

    boolean supports(String platformCode);

    record Account(long tenantId, long platformId) {}
    record Money(long minorUnits, String currency) {}
    record Line(String sourceProductId, String sourceSkuId, int quantity) {}
    record Change(String sourceProductId, String sourceSkuId, Money cost, Integer available,
                  Boolean listed, String version, Instant observedAt) {}
    record Changes(List<Change> items, String nextCursor, boolean hasMore) {}
    record Purchase(String requestId, List<Line> lines, Money maxTotal, String deliveryAddressRef) {}
    record OrderResult(String supplierOrderId, String status, Money total) {}
    record Parcel(String packageId, String carrier, String trackingNo, List<Line> lines) {}
    record ReturnRequest(String requestId, String supplierOrderId, List<Line> lines,
                         String reason, Money requestedAmount) {}
    record ReturnResult(String supplierReturnId, String status, Money refunded) {}

    interface Authorization extends SupplyPlatform {
        // 适配器负责安全存储轮换后的令牌，仅返回有效期。
        Instant refresh(Account account, long expectedVersion);
    }

    interface Catalog extends SupplyPlatform {
        // 缺失的价格、库存和上下架状态必须保留 null，禁止套用导入表单默认值。
        Changes changes(Account account, String cursor, int limit);
    }

    interface Procurement extends SupplyPlatform {
        OrderResult submit(Account account, Purchase purchase);
        OrderResult findByRequestId(Account account, String requestId);
        OrderResult cancel(Account account, String supplierOrderId, String requestId);
    }

    interface Logistics extends SupplyPlatform {
        List<Parcel> shipments(Account account, String supplierOrderId);
    }

    interface AfterSale extends SupplyPlatform {
        ReturnResult apply(Account account, ReturnRequest request);
        ReturnResult findReturnByRequestId(Account account, String requestId);
    }
}
