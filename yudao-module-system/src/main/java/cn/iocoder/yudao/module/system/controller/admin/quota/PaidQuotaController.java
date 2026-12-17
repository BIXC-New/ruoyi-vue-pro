package cn.iocoder.yudao.module.system.controller.admin.quota;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.infra.framework.quota.PaidQuotaService;
import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.BAD_REQUEST;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 收费接口租户额度")
@RestController
@RequestMapping("/system/paid-quota")
@RequiredArgsConstructor
public class PaidQuotaController {
    private final PaidQuotaService service;

    @GetMapping("/list")
    @PreAuthorize("@ss.hasPermission('system:paid-quota:query')")
    @Operation(summary = "查询本租户收费接口限额", description = "返回生效额度、统计单位、部署上限及修改版本，不代表剩余额度。")
    public CommonResult<List<PaidQuotaService.Entry>> list() {
        return success(service.list());
    }

    @PutMapping("/update")
    @PreAuthorize("@ss.hasPermission('system:paid-quota:update')")
    @Operation(summary = "修改本租户单项收费额度", description = "按查询版本更新，不清空用量；修改冲突需重新查询。")
    public CommonResult<Boolean> update(@RequestBody @Schema(implementation = Update.class) JsonNode body) {
        if (!body.isObject() || body.size() != 3 || !body.path("key").isTextual()
                || !body.path("limit").isIntegralNumber() || !body.path("limit").canConvertToInt()
                || !body.path("version").isIntegralNumber() || !body.path("version").canConvertToLong()) {
            throw exception(BAD_REQUEST);
        }
        service.update(body.get("key").textValue(), body.get("limit").intValue(), body.get("version").longValue());
        return success(true);
    }

    public record Update(@Schema(description = "列表中的规则标识") String key,
                         @Schema(description = "正整数，不超过该项部署上限") int limit,
                         @Schema(description = "列表中的当前版本") long version) {}
}
