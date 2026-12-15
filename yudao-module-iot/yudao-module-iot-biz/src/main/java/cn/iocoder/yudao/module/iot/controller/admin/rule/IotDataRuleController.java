package cn.iocoder.yudao.module.iot.controller.admin.rule;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.iot.controller.admin.rule.vo.data.rule.IotDataRulePageReqVO;
import cn.iocoder.yudao.module.iot.controller.admin.rule.vo.data.rule.IotDataRuleRespVO;
import cn.iocoder.yudao.module.iot.controller.admin.rule.vo.data.rule.IotDataRuleSaveReqVO;
import cn.iocoder.yudao.module.iot.dal.dataobject.rule.IotDataRuleDO;
import cn.iocoder.yudao.module.iot.service.rule.data.IotDataRuleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - IoT 数据流转规则", description = "提供数据流转规则相关接口，负责管理联动、告警和数据转发规则。")
@RestController
@RequestMapping("/iot/data-rule")
@Validated
public class IotDataRuleController {

    @Resource
    private IotDataRuleService dataRuleService;

    @PostMapping("/create")
    @Operation(summary = "创建数据流转规则", description = "提交数据流转规则名称、数据流转规则描述、数据流转规则状态，创建数据流转规则；返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('iot:data-rule:create')")
    public CommonResult<Long> createDataRule(@Valid @RequestBody IotDataRuleSaveReqVO createReqVO) {
        return success(dataRuleService.createDataRule(createReqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "更新数据流转规则", description = "提交数据流转规则编号、数据流转规则名称、数据流转规则描述、数据流转规则状态，更新数据流转规则；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('iot:data-rule:update')")
    public CommonResult<Boolean> updateDataRule(@Valid @RequestBody IotDataRuleSaveReqVO updateReqVO) {
        dataRuleService.updateDataRule(updateReqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除数据流转规则", description = "传入编号，删除数据流转规则；返回操作结果。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@ss.hasPermission('iot:data-rule:delete')")
    public CommonResult<Boolean> deleteDataRule(@RequestParam("id") Long id) {
        dataRuleService.deleteDataRule(id);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "查询数据流转规则", description = "传入编号，查询数据流转规则；返回数据流转规则详情。")
    @Parameter(name = "id", description = "编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('iot:data-rule:query')")
    public CommonResult<IotDataRuleRespVO> getDataRule(@RequestParam("id") Long id) {
        IotDataRuleDO dataRule = dataRuleService.getDataRule(id);
        return success(BeanUtils.toBean(dataRule, IotDataRuleRespVO.class));
    }

    @GetMapping("/page")
    @Operation(summary = "查询数据流转规则分页", description = "按数据流转规则名称、数据流转规则状态、创建时间等筛选条件和分页参数，查询数据流转规则分页；返回当前页记录和总条数。")
    @PreAuthorize("@ss.hasPermission('iot:data-rule:query')")
    public CommonResult<PageResult<IotDataRuleRespVO>> getDataRulePage(@Valid IotDataRulePageReqVO pageReqVO) {
        PageResult<IotDataRuleDO> pageResult = dataRuleService.getDataRulePage(pageReqVO);
        return success(BeanUtils.toBean(pageResult, IotDataRuleRespVO.class));
    }

}