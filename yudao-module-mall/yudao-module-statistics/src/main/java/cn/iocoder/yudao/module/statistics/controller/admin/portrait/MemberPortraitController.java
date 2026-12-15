package cn.iocoder.yudao.module.statistics.controller.admin.portrait;

import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Operation;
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

@Tag(name = "管理后台 - 商城会员交易画像", description = "查看当前租户会员的交易分群和个人交易概况，不使用生日或性别分群。")
@RestController
@RequestMapping("/statistics/member-portrait")
@PreAuthorize("@ss.hasPermission('statistics:member:query') and @ss.hasPermission('member:user:query')")
@RequiredArgsConstructor
@Validated
public class MemberPortraitController {

    private final MemberPortraitService service;

    @GetMapping("/overview")
    @Operation(summary = "查询会员交易分群概况", description = "查询当前租户会员交易行为分群概况。分群按实付行为和距上次付款天数计算，不使用性别或生日。")
    public CommonResult<Overview> overview() {
        return success(service.overview());
    }

    @GetMapping("/page")
    @Operation(summary = "分页查询会员交易画像", description = "分页查看当前租户的会员交易画像；可按会员编号及分群筛选，不返回生日、性别或联系方式。")
    @Parameter(name = "pageNo", description = "页码，从 1 开始", required = false)
    @Parameter(name = "pageSize", description = "每页记录数", required = false)
    @Parameter(name = "segment", description = "会员画像分群代码", required = false)
    @Parameter(name = "userId", description = "会员编号", required = false)
    public CommonResult<PageResult<Row>> page(@RequestParam(defaultValue = "1") @Min(1) int pageNo,
                                              @RequestParam(defaultValue = "10") @Min(1) @Max(100) int pageSize,
                                              @RequestParam(required = false) Segment segment,
                                              @RequestParam(required = false) @Min(1) Long userId) {
        return success(service.page(pageNo, pageSize, segment, userId));
    }

    @GetMapping("/get")
    @Operation(summary = "查询指定会员交易画像", description = "查看有权访问的本租户指定会员画像和最近交易。详情可返回会员档案已填写的生日和性别，不用于分群。")
    @Parameter(name = "userId", description = "会员编号", required = true)
    public CommonResult<Detail> get(@RequestParam("userId") @Min(1) long userId) {
        return success(service.get(userId));
    }
}
