package cn.iocoder.yudao.module.trade.framework.delivery.core.local;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 同城配送服务商策略。各实现负责平台鉴权、地址解析和平台状态映射。
 */
public interface LocalDeliveryClient {

    String getProvider();

    String getProviderName();

    /**
     * 定位服务地址。无法准确匹配地址及行政区时返回空。坐标使用 GCJ-02。
     */
    Optional<Coordinates> locate(Address address);

    /**
     * 反查当前位置所属行政区，仅用于商品页预判。
     */
    default Optional<Integer> locateArea(Coordinates coordinates) {
        return Optional.empty();
    }

    /**
     * 校验线路可达并询价。不可达时返回空，金额单位为分。
     */
    Optional<Quote> quote(Route route);

    /**
     * 以 requestNo 幂等创建配送单。明确拒绝时抛出 RejectedException。
     */
    Progress create(String requestNo, Dispatch dispatch);

    /**
     * 按商家请求号查单。仅在确认配送单不存在时返回空。
     */
    Optional<Progress> query(String requestNo);

    /**
     * 取消配送单。重复取消返回当前结果。
     */
    Progress cancel(String requestNo);

    /**
     * 校验回调签名和商家请求号。配送状态以主动查单为准。
     */
    boolean verifyCallback(String requestNo, Map<String, String> headers, String body);

    record Coordinates(double latitude, double longitude) {

        public boolean isValid() {
            return Double.isFinite(latitude) && Math.abs(latitude) <= 90
                    && Double.isFinite(longitude) && Math.abs(longitude) <= 180;
        }

    }

    record Address(String name, String mobile, Integer areaId, String areaName, String detail,
                   Coordinates coordinates) {
    }

    record Goods(String name, int quantity, Double weightKg) {
    }

    record Route(Address sender, Address receiver, List<Goods> goods) {
    }

    record Quote(int fee, LocalDateTime estimatedArrival, String reference) {
    }

    record Dispatch(String provider, Route route, Quote quote) {
    }

    record Progress(String platformOrderId, Status status, LocalDateTime occurredAt,
                    String riderName, String riderContact) {
    }

    record Event(String operation, String status, LocalDateTime time, String message) {
    }

    enum Status {
        WAITING_ACCEPTANCE, WAITING_PICKUP, DELIVERING, DELIVERED, CANCELLED, EXCEPTION
    }

    class RejectedException extends RuntimeException {

        public RejectedException(String message) {
            super(message);
        }

    }

}
