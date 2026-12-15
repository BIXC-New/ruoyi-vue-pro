package cn.iocoder.yudao.module.trade.controller.app.aftersale;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSaleEvidenceService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSaleCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSaleDeliveryReqVO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSalePageReqVO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSaleRespVO;
import cn.iocoder.yudao.module.trade.controller.app.base.TradeAppProductLocalizer;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.config.TradeConfigDO;
import cn.iocoder.yudao.module.trade.service.exception.TradeMoneyService;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.RefundTrace;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSaleService;
import cn.iocoder.yudao.module.trade.service.config.TradeConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "用户 App - 交易售后", description = "供商城买家使用，涵盖交易售后相关接口。涉及个人记录的操作按当前账户范围处理。")
@RestController
@RequestMapping("/trade/after-sale")
@Validated
@Slf4j
public class AppAfterSaleController {

    @Resource
    private AfterSaleEvidenceService evidence;

    @PostMapping("/evidence/upload")
    @Operation(summary = "上传售后凭证", description = "上传当前会员售后凭证，返回用于提交售后申请的凭证引用；文件按类型和大小限制校验，不返回公开访问地址。")
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @Parameter(name = "orderItemId", description = "订单商品行编号", required = true)
    public CommonResult<AfterSaleEvidenceService.Attachment> uploadEvidence(
            @RequestParam("orderItemId") long orderItemId, @Parameter(description = "售后凭证文件") @RequestParam("file") MultipartFile file) {
        return success(evidence.upload(orderItemId, file));
    }

    @GetMapping("/evidence/content")
    @Operation(summary = "读取本人的售后凭证", description = "读取当前会员有权查看的指定售后凭证文件；必须同时匹配售后编号及附件引用。")
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @Parameter(name = "afterSaleId", description = "售后单编号", required = true)
    @Parameter(name = "attachmentRef", description = "售后附件引用", required = true)
    public ResponseEntity<byte[]> getEvidence(@RequestParam("afterSaleId") long afterSaleId,
                                              @RequestParam("attachmentRef") String ref) {
        return evidence.memberContent(afterSaleId, ref);
    }

    @Resource
    private TradeMoneyService money;
    @Resource
    private AfterSaleService afterSaleService;
    @Resource
    private TradeAppProductLocalizer productLocalizer;
    @Resource
    private TradeConfigService tradeConfigService;

    @GetMapping(value = "/page")
    @Operation(summary = "获得售后分页", description = "分页查询当前会员自己的售后记录。")
    public CommonResult<PageResult<AppAfterSaleRespVO>> getAfterSalePage(AppAfterSalePageReqVO pageReqVO) {
        PageResult<AfterSaleDO> pageResult = afterSaleService.getAfterSalePage(getLoginUserId(), pageReqVO);
        PageResult<AppAfterSaleRespVO> result = BeanUtils.toBean(pageResult, AppAfterSaleRespVO.class);
        localizeAfterSales(result.getList());
        return success(result);
    }

    @GetMapping(value = "/get")
    @Operation(summary = "获得售后订单", description = "查看当前会员自己的一笔售后及处理状态。")
    @Parameter(name = "id", description = "售后编号", required = true, example = "1")
    public CommonResult<AppAfterSaleRespVO> getAfterSale(@RequestParam("id") Long id) {
        AfterSaleDO afterSale = afterSaleService.getAfterSale(getLoginUserId(), id);
        AppAfterSaleRespVO result = BeanUtils.toBean(afterSale, AppAfterSaleRespVO.class);
        if (result != null) {
            localizeAfterSales(Collections.singletonList(result));
        }
        return success(result);
    }

    private void localizeAfterSales(List<AppAfterSaleRespVO> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        // 仅查询当前会员分页/详情中已有权限的售后单，不向会员端暴露渠道原始数据。
        List<Long> pending = items.stream().filter(row -> AfterSaleStatusEnum.WAIT_REFUND.getStatus().equals(row.getStatus()))
                .map(AppAfterSaleRespVO::getId).toList();
        var traces = money.refundTraces(pending);
        for (AppAfterSaleRespVO row : items) {
            if (AfterSaleStatusEnum.WAIT_REFUND.getStatus().equals(row.getStatus())) {
                RefundTrace trace = traces.get(row.getId());
                row.setRefundState(trace == null ? "REVIEW" : trace.getState());
            }
        }
        productLocalizer.localize(items, AppAfterSaleRespVO::getSpuId, AppAfterSaleRespVO::getSpuName,
                AppAfterSaleRespVO::setSpuName, AppAfterSaleRespVO::getProperties);
        if (!MallLanguage.CHINESE.equals(MallLanguage.current()) && !items.isEmpty()) {
            TradeConfigDO config = tradeConfigService.getTradeConfig();
            items.forEach(item -> item.setApplyReason(
                    TradeAppAfterSaleReasons.localizedReason(config, item.getWay(), item.getApplyReason())));
        }
    }

    @PostMapping(value = "/create")
    @Operation(summary = "申请售后", description = "当前会员为本人订单商品行申请售后。orderItemId 为订单商品行编号；way 为 10（仅退款）或 20（退货退款），refundPrice 为分且须等于该行实付金额。成功只表示生成申请并进入审核，不表示开始退款或到账；同一商品行已有申请时不重复受理。")
    public CommonResult<Long> createAfterSale(@Valid @RequestBody AppAfterSaleCreateReqVO createReqVO) {
        if (!MallLanguage.CHINESE.equals(MallLanguage.current())) {
            createReqVO.setApplyReason(TradeAppAfterSaleReasons.originalReason(
                    tradeConfigService.getTradeConfig(), createReqVO.getWay(), createReqVO.getApplyReason()));
        }
        return success(afterSaleService.createAfterSale(getLoginUserId(), createReqVO));
    }

    @PutMapping(value = "/delivery")
    @Operation(summary = "退回货物", description = "为本人已获商家同意退货的售后提交快递公司和运单，进入待签收处理。")
    public CommonResult<Boolean> deliveryAfterSale(@Valid @RequestBody AppAfterSaleDeliveryReqVO deliveryReqVO) {
        afterSaleService.deliveryAfterSale(getLoginUserId(), deliveryReqVO);
        return success(true);
    }

    @DeleteMapping(value = "/cancel")
    @Operation(summary = "取消售后", description = "撤销当前会员自己的售后申请，仅允许待审核、已同意或已寄回等可撤销环节。")
    @Parameter(name = "id", description = "售后编号", required = true, example = "1")
    public CommonResult<Boolean> cancelAfterSale(@RequestParam("id") Long id) {
        afterSaleService.cancelAfterSale(getLoginUserId(), id);
        return success(true);
    }

}
