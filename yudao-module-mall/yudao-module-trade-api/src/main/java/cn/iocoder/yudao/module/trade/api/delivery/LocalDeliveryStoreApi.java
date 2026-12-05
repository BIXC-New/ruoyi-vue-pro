package cn.iocoder.yudao.module.trade.api.delivery;

public interface LocalDeliveryStoreApi {

    /**
     * 校验商品绑定的同城发货门店及配送范围。
     */
    void validateLocalDeliveryStore(Long storeId);

}
