package cn.iocoder.yudao.module.member.controller.app.user;

import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.member.controller.app.user.vo.AppAgeProfileReqVO;
import cn.iocoder.yudao.module.member.service.age.MemberAgePolicy;
import cn.iocoder.yudao.module.member.service.age.MemberAgeService;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "用户端 - 购买年龄资料", description = "查询下单年龄要求，并维护本人的生日验证资料。")
@RestController
@RequiredArgsConstructor
public class AppMemberAgeController {

    private final MemberAgeService service;
    private final MemberAgePolicy policy;

    @GetMapping("/member/auth/age-policy")
    @Operation(summary = "查询购买年龄要求", description = "返回下单前的最低年龄门槛，可在未登录时查阅。浏览商城不受该门槛限制。")
    @PermitAll
    public CommonResult<Map<String, Integer>> policy() {
        return success(Map.of("minimumAge", policy.minimumAge()));
    }

    @GetMapping("/member/user/age-status")
    @Operation(summary = "查询本人购买年龄状态", description = "登录后可按已登记的出生日期查看是否达到购买年龄；本接口不办理实名或证件验证。")
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public CommonResult<MemberAgePolicy.Result> status() {
        return success(service.status());
    }

    @PutMapping("/member/user/complete-age-profile")
    @Operation(summary = "补充本人出生日期", description = "为当前会员登记年龄资料并返回购买年龄状态。未达到购买年龄仍可使用非购买功能。")
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public CommonResult<MemberAgePolicy.Result> complete(@Valid @RequestBody AppAgeProfileReqVO input) {
        return success(service.complete(input));
    }
}
