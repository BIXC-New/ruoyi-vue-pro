package cn.iocoder.yudao.module.trade.controller.admin.aftersale;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSaleEvidenceService;
import org.springframework.http.ResponseEntity;
import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionService;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.RefundResult;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.SyncRequest;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.member.api.user.dto.MemberUserRespDTO;
import cn.iocoder.yudao.module.pay.api.notify.dto.PayRefundNotifyReqDTO;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.*;
import cn.iocoder.yudao.module.trade.convert.aftersale.AfterSaleConvert;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleLogDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSaleLogService;
import cn.iocoder.yudao.module.trade.service.exception.TradeMoneyService;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.RefundTrace;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSaleService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSet;
import static cn.iocoder.yudao.framework.common.util.servlet.ServletUtils.getClientIP;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "管理后台 - 售后订单", description = "供管理后台使用，涵盖售后订单相关接口。各操作按接口权限和业务条件执行。")
@RestController
@RequestMapping("/trade/after-sale")
@Validated
@Slf4j
public class AfterSaleController {

    @Resource
    private AfterSaleEvidenceService evidence;

    @GetMapping("/evidence/content")
    @Operation(summary = "读取后台售后凭证", description = "在具有售后查询权限时读取与指定售后单关联的附件文件。")
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @PreAuthorize("@ss.hasPermission('trade:after-sale:query')")
    @Parameter(name = "afterSaleId", description = "售后单编号", required = true)
    @Parameter(name = "attachmentRef", description = "售后附件引用", required = true)
    public ResponseEntity<byte[]> getEvidence(@RequestParam("afterSaleId") long afterSaleId,
                                              @RequestParam("attachmentRef") String ref) {
        return evidence.adminContent(afterSaleId, ref);
    }

    @Resource
    private SecurityFrameworkService security;
    @Resource
    private TradeMoneyService money;
    @Resource
    private AfterSaleService afterSaleService;
    @Resource
    private TradeOrderQueryService tradeOrderQueryService;
    @Resource
    private TradeOrderUpdateService tradeOrderUpdateService;
    @Resource
    private AfterSaleLogService afterSaleLogService;
    @Resource
    private MemberUserApi memberUserApi;

    @GetMapping("/page")
    @Operation(summary = "获得售后订单分页", description = "后台按当前租户分页筛选售后单及处理进度。")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:query')")
    public CommonResult<PageResult<AfterSaleRespPageItemVO>> getAfterSalePage(@Valid AfterSalePageReqVO pageVO) {
        // 查询售后
        PageResult<AfterSaleDO> pageResult = afterSaleService.getAfterSalePage(pageVO);
        if (CollUtil.isEmpty(pageResult.getList())) {
            return success(PageResult.empty(pageResult.getTotal()));
        }

        // 查询会员
        Map<Long, MemberUserRespDTO> memberUsers = memberUserApi.getUserMap(
                convertSet(pageResult.getList(), AfterSaleDO::getUserId));
        PageResult<AfterSaleRespPageItemVO> result = AfterSaleConvert.INSTANCE.convertPage(pageResult, memberUsers);
        var traces = money.refundTraces(result.getList().stream()
                .filter(row -> AfterSaleStatusEnum.WAIT_REFUND.getStatus().equals(row.getStatus()))
                .map(AfterSaleRespPageItemVO::getId).toList());
        result.getList().forEach(row -> {
            if (AfterSaleStatusEnum.WAIT_REFUND.getStatus().equals(row.getStatus())) {
                RefundTrace trace = traces.get(row.getId());
                row.setRefundState(trace == null ? "REVIEW" : trace.getState());
            }
        });
        return success(result);
    }

    @Resource
    private TradeOrderExceptionService exceptionService;

    @PutMapping("/sync-refunded")
    @Operation(summary = "同步现有退款结果", description = "后台在已有退款结果与交易售后不一致时使用。请求 id 为售后编号，只核对现有退款记录并同步，可能推进售后或订单商品状态，但不重新发起退款。已同步时不重复执行后续处理。")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:query') and @ss.hasPermission('trade:after-sale:refund')")
    public CommonResult<RefundResult> syncRefunded(@Valid @RequestBody SyncRequest request) {
        return success(exceptionService.syncRefunded(request.id()));
    }

    @GetMapping("/get-detail")
    @Operation(summary = "获得售后订单详情", description = "查询当前租户一笔售后、关联商品行和处理日志，用于核对申请及资金状态。")
    @Parameter(name = "id", description = "售后编号", required = true, example = "1")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:query')")
    public CommonResult<AfterSaleDetailRespVO> getOrderDetail(@RequestParam("id") Long id) {
        // 查询订单
        AfterSaleDO afterSale = afterSaleService.getAfterSale(id);
        if (afterSale == null) {
            return success(null);
        }

        // 查询订单
        TradeOrderDO order = tradeOrderQueryService.getOrder(afterSale.getOrderId());
        // 查询订单项
        TradeOrderItemDO orderItem = tradeOrderQueryService.getOrderItem(afterSale.getOrderItemId());
        // 拼接数据
        MemberUserRespDTO user = memberUserApi.getUser(afterSale.getUserId());
        List<AfterSaleLogDO> logs = afterSaleLogService.getAfterSaleLogList(afterSale.getId());
        AfterSaleDetailRespVO detail = AfterSaleConvert.INSTANCE.convert(afterSale, order, orderItem, user, logs);
        if (AfterSaleStatusEnum.WAIT_REFUND.getStatus().equals(afterSale.getStatus())) {
            RefundTrace trace = money.refundTraces(List.of(id)).get(id);
            detail.setRefundState(trace == null ? "REVIEW" : trace.getState());
            if (trace != null && !"REVIEW".equals(trace.getState())) {
                if (afterSale.getPayRefundId() == null && "SUCCESS".equals(trace.getState())) {
                    // 仅为判定是否可以人工同步，真正的绑定须在同步命令中重新核验。
                    afterSale.setPayRefundId(trace.getRefundId());
                }
                if ("FAILURE".equals(trace.getState()) && security.hasPermission("pay:refund:query")) {
                    String code = trace.getErrorCode();
                    if (code != null && code.matches("[a-zA-Z0-9_.:-]{1,48}")) {
                        detail.setRefundErrorCode(code);
                    }
                }
            }
        }
        detail.setCanSyncRefunded("SUCCESS".equals(detail.getRefundState()) && exceptionService.canSyncRefunded(afterSale));
        return success(detail);
    }

    @PutMapping("/agree")
    @Operation(summary = "同意售后", description = "审批待处理售后；仅退款进入待退款，退货退款进入等待买家寄回，不表示已到账。")
    @Parameter(name = "id", description = "售后编号", required = true, example = "1")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:agree')")
    public CommonResult<Boolean> agreeAfterSale(@RequestParam("id") Long id) {
        afterSaleService.agreeAfterSale(getLoginUserId(), id);
        return success(true);
    }

    @PutMapping("/disagree")
    @Operation(summary = "拒绝售后", description = "驳回待审核申请，记录拒绝理由并结束当前申请。")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:disagree')")
    public CommonResult<Boolean> disagreeAfterSale(@RequestBody AfterSaleDisagreeReqVO confirmReqVO) {
        afterSaleService.disagreeAfterSale(getLoginUserId(), confirmReqVO);
        return success(true);
    }

    @PutMapping("/receive")
    @Operation(summary = "确认收货", description = "用于运营确认收到买家退回的商品。id 为售后编号，qualifiedCount 为合格实收件数，不得超出原订单行数量。符合状态时登记验收并进入待退款，会安排通知；响应不表示已退款。只允许从可验收状态推进，已验收后不要重复提交。")
    @Parameter(name = "id", description = "售后编号", required = true, example = "1")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:receive')")
    @Parameter(name = "qualifiedCount", description = "合格实收件数", required = false)
    public CommonResult<Boolean> receiveAfterSale(@RequestParam("id") Long id,
                                                  @RequestParam(value = "qualifiedCount", defaultValue = "0") Integer qualifiedCount) {
        afterSaleService.receiveAfterSale(getLoginUserId(), id, qualifiedCount);
        return success(true);
    }

    @PutMapping("/refuse")
    @Operation(summary = "拒绝收货", description = "拒绝不符合条件的已寄回退货并记录原因，不发起退款。")
    @Parameter(name = "id", description = "售后编号", required = true, example = "1")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:receive')")
    public CommonResult<Boolean> refuseAfterSale(AfterSaleRefuseReqVO refuseReqVO) {
        afterSaleService.refuseAfterSale(getLoginUserId(), refuseReqVO);
        return success(true);
    }

    @PutMapping("/refund")
    @Operation(summary = "确认退款", description = "后台在核对待退款的售后单后使用，id 为售后编号；金额由系统按已核定的订单行计算，单位分。非零金额可能向支付渠道发起原路退款，成功响应不代表到账，随后查看退款状态。不要把超时当退款失败盲目重发。")
    @Parameter(name = "id", description = "售后编号", required = true, example = "1")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:refund')")
    public CommonResult<Boolean> refundAfterSale(@RequestParam("id") Long id) {
        money.validateRefundSubmission(id);
        afterSaleService.refundAfterSale(getLoginUserId(), getClientIP(), id);
        return success(true);
    }

    @PostMapping("/update-refunded")
    @Operation(summary = "更新售后订单为已退款", description = "供支付服务同步退款结果，核对售后、订单、退款单和金额；已处理的同一笔成功结果不重复推进。")
    // 由 pay-module 支付服务，进行回调，可见 PayNotifyJob
    @PermitAll // 无需登录，安全由 AfterSaleService 内部校验实现
    public CommonResult<Boolean> updateAfterSaleRefunded(@RequestBody PayRefundNotifyReqDTO notifyReqDTO) {
        log.info("[updateAfterRefund][notifyReqDTO({})]", notifyReqDTO);
        if (StrUtil.startWithAny(notifyReqDTO.getMerchantRefundId(), "order-")) {
            Long orderId = Long.parseLong(StrUtil.subAfter(notifyReqDTO.getMerchantRefundId(), "order-", true));
            tradeOrderUpdateService.updatePaidOrderRefunded(orderId, notifyReqDTO.getPayRefundId());
        } else {
            afterSaleService.updateAfterSaleRefunded(
                    Long.parseLong(notifyReqDTO.getMerchantRefundId()),
                    Long.parseLong(notifyReqDTO.getMerchantOrderId()),
                    notifyReqDTO.getPayRefundId());
        }
        return success(true);
    }

}
