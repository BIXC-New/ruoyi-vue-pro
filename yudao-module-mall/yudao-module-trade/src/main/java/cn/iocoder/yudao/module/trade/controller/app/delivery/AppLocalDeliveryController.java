package cn.iocoder.yudao.module.trade.controller.app.delivery;

import io.swagger.v3.oas.annotations.tags.Tag;
import cn.hutool.core.collection.CollUtil;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuRespDTO;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Coordinates;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryMessages;
import cn.iocoder.yudao.module.trade.service.delivery.LocalDeliveryCheckoutService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.DELIVERY_LOCAL_UNAVAILABLE;

@Tag(name = "用户 App - 同城配送范围", description = "根据商品及当前位置查询配送预判，不创建订单或承诺最终运费。")
@RestController
@RequestMapping("/trade/delivery/local")
@RequiredArgsConstructor
public class AppLocalDeliveryController {

    private final ProductSpuApi productSpuApi;
    private final LocalDeliveryCheckoutService checkoutService;

    @PostMapping("/preview")
    @ApiAccessLog(requestEnable = false)
    @Operation(summary = "预判同城配送覆盖范围", description = "使用商品与经纬度查询指定地点是否可能配送；此结果仅为结算前提示，最终是否可配送和运费以下单时核验为准。")
    public CommonResult<String> preview(@RequestBody PreviewRequest request) {
        if (request.spuId() == null || request.latitude() == null || request.longitude() == null) {
            throw LocalDeliveryMessages.localizeException(exception(DELIVERY_LOCAL_UNAVAILABLE, "缺少商品或位置信息"));
        }
        Coordinates position = new Coordinates(request.latitude(), request.longitude());
        if (!position.isValid()) {
            throw LocalDeliveryMessages.localizeException(exception(DELIVERY_LOCAL_UNAVAILABLE, "当前位置无效"));
        }
        ProductSpuRespDTO product = productSpuApi.validateSpuList(List.of(request.spuId())).get(0);
        if (!CollUtil.contains(product.getDeliveryTypes(), DeliveryTypeEnum.LOCAL.getType())) {
            throw LocalDeliveryMessages.localizeException(exception(DELIVERY_LOCAL_UNAVAILABLE, "商品未启用同城配送"));
        }
        try {
            return success(LocalDeliveryMessages.localize(checkoutService.preview(product.getLocalDeliveryStoreId(), position)));
        } catch (ServiceException ex) {
            throw LocalDeliveryMessages.localizeException(ex);
        }
    }

    public record PreviewRequest(Long spuId, Double latitude, Double longitude) {
    }

}
