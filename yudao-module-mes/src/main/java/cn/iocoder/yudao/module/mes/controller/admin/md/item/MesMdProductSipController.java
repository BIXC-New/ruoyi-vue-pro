package cn.iocoder.yudao.module.mes.controller.admin.md.item;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.mes.controller.admin.md.item.vo.sip.MesMdProductSipPageReqVO;
import cn.iocoder.yudao.module.mes.controller.admin.md.item.vo.sip.MesMdProductSipRespVO;
import cn.iocoder.yudao.module.mes.controller.admin.md.item.vo.sip.MesMdProductSipSaveReqVO;
import cn.iocoder.yudao.module.mes.dal.dataobject.md.item.MesMdProductSipDO;
import cn.iocoder.yudao.module.mes.service.md.item.MesMdProductSipService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - MES 产品SIP", description = "提供产品SIP相关接口，负责维护生产业务使用的基础资料。")
@RestController
@RequestMapping("/mes/md/product-sip")
@Validated
public class MesMdProductSipController {

    @Resource
    private MesMdProductSipService productSipService;

    @PostMapping("/create")
    @Operation(summary = "创建产品SIP", description = "提交物料产品ID、排列顺序、工序ID，创建产品SIP；返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('mes:md-item:create')")
    public CommonResult<Long> createProductSip(@Valid @RequestBody MesMdProductSipSaveReqVO createReqVO) {
        return success(productSipService.createProductSip(createReqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "更新产品SIP", description = "提交SIP编号、物料产品ID、排列顺序、工序ID，更新产品SIP；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('mes:md-item:update')")
    public CommonResult<Boolean> updateProductSip(@Valid @RequestBody MesMdProductSipSaveReqVO updateReqVO) {
        productSipService.updateProductSip(updateReqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除产品SIP", description = "传入编号，删除产品SIP；返回操作结果。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@ss.hasPermission('mes:md-item:delete')")
    public CommonResult<Boolean> deleteProductSip(@RequestParam("id") Long id) {
        productSipService.deleteProductSip(id);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "查询产品SIP", description = "传入编号，查询产品SIP；返回产品SIP详情。")
    @Parameter(name = "id", description = "编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('mes:md-item:query')")
    public CommonResult<MesMdProductSipRespVO> getProductSip(@RequestParam("id") Long id) {
        MesMdProductSipDO sip = productSipService.getProductSip(id);
        return success(BeanUtils.toBean(sip, MesMdProductSipRespVO.class));
    }

    @GetMapping("/page")
    @Operation(summary = "查询产品SIP分页", description = "按物料产品ID、标题等筛选条件和分页参数，查询产品SIP分页；返回当前页记录和总条数。")
    @PreAuthorize("@ss.hasPermission('mes:md-item:query')")
    public CommonResult<PageResult<MesMdProductSipRespVO>> getProductSipPage(@Valid MesMdProductSipPageReqVO pageReqVO) {
        PageResult<MesMdProductSipDO> pageResult = productSipService.getProductSipPage(pageReqVO);
        // TODO @芋艿：工序模块实现后，补充 processCode/processName 的 JOIN 逻辑
        return success(BeanUtils.toBean(pageResult, MesMdProductSipRespVO.class));
    }

    @GetMapping("/list-by-item-id")
    @Operation(summary = "根据物料产品编号，获得产品SIP列表", description = "传入参数 itemId，根据物料产品编号，获得产品SIP列表；返回符合条件的列表。")
    @Parameter(name = "itemId", description = "物料产品编号", required = true, example = "69")
    @PreAuthorize("@ss.hasPermission('mes:md-item:query')")
    public CommonResult<List<MesMdProductSipRespVO>> getProductSipListByItemId(
            @RequestParam("itemId") Long itemId) {
        List<MesMdProductSipDO> list = productSipService.getProductSipListByItemId(itemId);
        // TODO @芋艿：工序模块实现后，补充 processCode/processName 的 JOIN 逻辑
        return success(BeanUtils.toBean(list, MesMdProductSipRespVO.class));
    }

}
