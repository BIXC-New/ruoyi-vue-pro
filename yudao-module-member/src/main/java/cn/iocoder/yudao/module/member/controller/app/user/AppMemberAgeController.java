package cn.iocoder.yudao.module.member.controller.app.user;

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

@RestController
@RequiredArgsConstructor
public class AppMemberAgeController {

    private final MemberAgeService service;
    private final MemberAgePolicy policy;

    @GetMapping("/member/auth/age-policy")
    @PermitAll
    public CommonResult<Map<String, Integer>> policy() {
        return success(Map.of("minimumAge", policy.minimumAge()));
    }

    @GetMapping("/member/user/age-status")
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public CommonResult<MemberAgePolicy.Result> status() {
        return success(service.status());
    }

    @PutMapping("/member/user/complete-age-profile")
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public CommonResult<MemberAgePolicy.Result> complete(@Valid @RequestBody AppAgeProfileReqVO input) {
        return success(service.complete(input));
    }
}
