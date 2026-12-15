package cn.iocoder.yudao.server.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.servlet.ServletUtils;
import jakarta.annotation.security.PermitAll;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.NOT_IMPLEMENTED;

/**
 * 默认 Controller，解决部分 module 未开启时的 404 提示。
 * 例如说，/bpm/** 路径，工作流
 *
 * @author 芋道源码
 */
@Tag(name = "服务启动与可选模块提示", description = "提供可选模块未启用时的提示，以及用于开发联调的入口。")
@RestController
@Slf4j
public class DefaultController {

    @Operation(summary = "工作流模块未启用提示", description = "工作流模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping("/admin-api/bpm/**")
    public CommonResult<Boolean> bpm404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[工作流模块 yudao-module-bpm - 已禁用][参考 https://doc.iocoder.cn/bpm/ 开启]");
    }

    @Operation(summary = "支付模块未启用提示", description = "支付模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping(value = { "/admin-api/pay/**"})
    public CommonResult<Boolean> pay404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[支付模块 yudao-module-pay - 已禁用][参考 https://doc.iocoder.cn/pay/build/ 开启]");
    }

    @Operation(summary = "报表模块未启用提示", description = "报表模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping(value = { "/admin-api/report/**"})
    public CommonResult<Boolean> report404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[报表模块 yudao-module-report - 已禁用][参考 https://doc.iocoder.cn/report/ 开启]");
    }

    @Operation(summary = "微信公众号模块未启用提示", description = "微信公众号模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping("/admin-api/mp/**")
    public CommonResult<Boolean> mp404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[微信公众号 yudao-module-mp - 已禁用][参考 https://doc.iocoder.cn/mp/build/ 开启]");
    }

    @Operation(summary = "商城模块未启用提示", description = "商城模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping(value = { "/admin-api/product/**", // 商品中心
            "/admin-api/trade/**", // 交易中心
            "/admin-api/promotion/**" }) // 营销中心
    public CommonResult<Boolean> mall404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[商城系统 yudao-module-mall - 已禁用][参考 https://doc.iocoder.cn/mall/build/ 开启]");
    }

    @Operation(summary = "进销存模块未启用提示", description = "进销存模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping("/admin-api/erp/**")
    public CommonResult<Boolean> erp404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[ERP 模块 yudao-module-erp - 已禁用][参考 https://doc.iocoder.cn/erp/build/ 开启]");
    }

    @Operation(summary = "仓储模块未启用提示", description = "仓储模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping(value = { "/admin-api/wms/**"})
    public CommonResult<Boolean> wms404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[WMS 仓库管理系统 yudao-module-wms - 已禁用][参考 https://doc.iocoder.cn/wms/build/ 开启]");
    }

    @Operation(summary = "客户关系模块未启用提示", description = "客户关系模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping("/admin-api/crm/**")
    public CommonResult<Boolean> crm404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[CRM 模块 yudao-module-crm - 已禁用][参考 https://doc.iocoder.cn/crm/build/ 开启]");
    }

    @Operation(summary = "制造执行模块未启用提示", description = "制造执行模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping(value = { "/admin-api/mes/**"})
    public CommonResult<Boolean> mes404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[MES 系统 yudao-module-mes - 已禁用][参考 https://doc.iocoder.cn/mes/build/ 开启]");
    }

    @Operation(summary = "人事模块未启用提示", description = "人事模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping("/admin-api/hrm/**")
    public CommonResult<Boolean> hrm404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[HRM 人力资源管理系统 yudao-module-hrm - 已禁用][参考 https://doc.iocoder.cn/hrm/build/ 开启]");
    }

    @Operation(summary = "财务模块未启用提示", description = "财务模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping("/admin-api/fms/**")
    public CommonResult<Boolean> fms404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[FMS 财务管理系统 yudao-module-fms - 已禁用][参考 https://doc.iocoder.cn/fms/build/ 开启]");
    }

    @Operation(summary = "项目模块未启用提示", description = "项目模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping("/admin-api/pms/**")
    public CommonResult<Boolean> pms404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[PMS 项目管理系统 yudao-module-pms - 已禁用][参考 https://doc.iocoder.cn/pms/build/ 开启]");
    }

    @Operation(summary = "办公模块未启用提示", description = "办公模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping("/admin-api/oa/**")
    public CommonResult<Boolean> oa404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[OA 协同办公 yudao-module-oa - 已禁用][参考 https://doc.iocoder.cn/oa/build/ 开启]");
    }

    @Operation(summary = "人工智能模块未启用提示", description = "人工智能模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping(value = { "/admin-api/ai/**"})
    public CommonResult<Boolean> ai404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[AI 大模型 yudao-module-ai - 已禁用][参考 https://doc.iocoder.cn/ai/build/ 开启]");
    }

    @Operation(summary = "物联网模块未启用提示", description = "物联网模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping(value = { "/admin-api/iot/**"})
    public CommonResult<Boolean> iot404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[IoT 物联网 yudao-module-iot - 已禁用][参考 https://doc.iocoder.cn/iot/build/ 开启]");
    }

    @Operation(summary = "即时通信模块未启用提示", description = "即时通信模块没有实际接口可处理该请求时，返回功能未启用提示，不办理业务。")
    @RequestMapping(value = { "/admin-api/im/**"})
    public CommonResult<Boolean> im404() {
        return CommonResult.error(NOT_IMPLEMENTED.getCode(),
                "[IM 即时通讯 yudao-module-im - 已禁用][参考 https://doc.iocoder.cn/im/build/ 开启]");
    }

    /**
     * 测试接口：打印 query、header、body
     */
    @Operation(summary = "处理开发联调请求", description = "仅用于开发联调请求处理。请不要传入凭证、个人资料或正式业务数据。")
    @RequestMapping(value = { "/test" })
    @PermitAll
    public CommonResult<Boolean> test(HttpServletRequest request) {
        // 打印查询参数
        log.info("Query: {}", ServletUtils.getParamMap(request));
        // 打印请求头
        log.info("Header: {}", ServletUtils.getHeaderMap(request));
        // 打印请求体
        log.info("Body: {}", ServletUtils.getBody(request));
        return CommonResult.success(true);
    }

}
