package cn.iocoder.yudao.server.controller;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.infra.framework.monitor.config.DiagnosticsEnvironmentPostProcessor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.security.PermitAll;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 本地联调只返回固定结果，既不读取也不回显请求数据。 */
@RestController
@ConditionalOnProperty(name = DiagnosticsEnvironmentPostProcessor.LOCAL, havingValue = "true")
@Tag(name = "本地联调", description = "仅显式启用单独的本地调试环境时可用。")
public class LocalDebugController {

    @RequestMapping("/test")
    @PermitAll
    @ApiAccessLog(enable = false, requestEnable = false, responseEnable = false)
    @Operation(summary = "检查本地联调响应", description = "返回固定的成功结果，不读取、回显或记录请求内容。")
    public CommonResult<Boolean> test() {
        return CommonResult.success(true);
    }
}
