package cn.iocoder.yudao.module.trade.controller.app.delivery;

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

@RestController
@RequestMapping("/trade/delivery/local")
@RequiredArgsConstructor
public class AppLocalDeliveryController {

    private final ProductSpuApi productSpuApi;
    private final LocalDeliveryCheckoutService checkoutService;

    @PostMapping("/preview")
    @ApiAccessLog(requestEnable = false)
    @Operation(summary = "按当前位置预判商品的同城配送范围")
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
