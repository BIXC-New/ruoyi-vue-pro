package cn.iocoder.yudao.module.trade.enums.aftersale;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 售后操作类型的枚举
 *
 * @author 陈賝
 * @since 2023/6/13 13:53
 */
@RequiredArgsConstructor
@Getter
public enum AfterSaleOperateTypeEnum {

    MEMBER_CREATE(10, "会员申请退款", "Refund requested"),
    ADMIN_AGREE_APPLY(11, "商家同意退款", "Seller approved the refund"),
    ADMIN_DISAGREE_APPLY(12, "商家拒绝退款", "Seller declined the refund"),
    MEMBER_DELIVERY(20, "会员填写退货物流信息，快递公司：{deliveryName}，快递单号：{logisticsNo}", "Return shipment submitted"),
    ADMIN_AGREE_RECEIVE(21, "商家收货", "Seller received the return"),
    ADMIN_DISAGREE_RECEIVE(22, "商家拒绝收货，原因：{reason}", "Seller declined the return"),
    ADMIN_REFUND(30, "商家发起退款", "Seller initiated the refund"),
    SYSTEM_REFUND_SUCCESS(31, "退款成功", "Refund completed"),
    SYSTEM_REFUND_FAIL(32, "退款失败", "Refund failed"),
    MEMBER_CANCEL(40, "会员取消退款", "Refund request canceled"),
    ;

    /**
     * 操作类型
     */
    private final Integer type;
    /**
     * 操作描述
     */
    private final String content;

    private final String englishContent;

    public static String getEnglishContentByType(Integer type) {
        for (AfterSaleOperateTypeEnum operation : values()) {
            if (operation.getType().equals(type)) {
                return operation.getEnglishContent();
            }
        }
        return "Service request updated";
    }

}
