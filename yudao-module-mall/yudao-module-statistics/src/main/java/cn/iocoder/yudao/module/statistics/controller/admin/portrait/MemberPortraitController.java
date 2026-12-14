package cn.iocoder.yudao.module.statistics.controller.admin.portrait;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.statistics.service.portrait.MemberPortraitService;
import cn.iocoder.yudao.module.statistics.service.portrait.PortraitModels.*;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@RestController
@RequestMapping("/statistics/member-portrait")
@PreAuthorize("@ss.hasPermission('statistics:member:query') and @ss.hasPermission('member:user:query')")
@RequiredArgsConstructor
@Validated
public class MemberPortraitController {

    private final MemberPortraitService service;

    @GetMapping("/overview")
    public CommonResult<Overview> overview() {
        return success(service.overview());
    }

    @GetMapping("/page")
    public CommonResult<PageResult<Row>> page(@RequestParam(defaultValue = "1") @Min(1) int pageNo,
                                              @RequestParam(defaultValue = "10") @Min(1) @Max(100) int pageSize,
                                              @RequestParam(required = false) Segment segment,
                                              @RequestParam(required = false) @Min(1) Long userId) {
        return success(service.page(pageNo, pageSize, segment, userId));
    }

    @GetMapping("/get")
    public CommonResult<Detail> get(@RequestParam("userId") @Min(1) long userId) {
        return success(service.get(userId));
    }
}
