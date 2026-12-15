package cn.iocoder.yudao.module.product.controller.app.spu;

import cn.hutool.core.collection.CollUtil;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.product.api.property.ProductPropertyApi;
import cn.iocoder.yudao.module.product.api.property.dto.ProductPropertyValueDetailRespDTO;
import cn.iocoder.yudao.module.product.controller.app.property.vo.value.AppProductPropertyValueDetailRespVO;
import cn.iocoder.yudao.module.product.controller.app.spu.vo.AppProductSpuDetailRespVO;
import cn.iocoder.yudao.module.product.controller.app.spu.vo.AppProductSpuPageReqVO;
import cn.iocoder.yudao.module.product.controller.app.spu.vo.AppProductSpuRespVO;
import cn.iocoder.yudao.module.product.dal.dataobject.sku.ProductSkuDO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import cn.iocoder.yudao.module.product.enums.spu.ProductSpuStatusEnum;
import cn.iocoder.yudao.module.product.service.history.ProductBrowseHistoryService;
import cn.iocoder.yudao.module.product.service.sku.ProductSkuService;
import cn.iocoder.yudao.module.product.service.spu.ProductSpuService;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertList;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSetByFlatMap;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.SPU_NOT_ENABLE;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.SPU_NOT_EXISTS;

@Tag(name = "用户 APP - 商品 SPU", description = "供商城买家使用，涵盖商品 SPU相关接口。涉及个人记录的操作按当前账户范围处理。")
@RestController
@RequestMapping("/product/spu")
@Validated
public class AppProductSpuController {

    @Resource
    private ProductSpuService productSpuService;
    @Resource
    private ProductSkuService productSkuService;
    @Resource
    private ProductPropertyApi productPropertyApi;
    @Resource
    private ProductBrowseHistoryService productBrowseHistoryService;

    @GetMapping("/list-by-ids")
    @Operation(summary = "获得商品 SPU 列表", description = "查询商品 SPU列表；返回符合请求条件的记录，供相关页面展示或选择。")
    @Parameter(name = "ids", description = "商品 SPU编号列表", required = true)
    @PermitAll
    public CommonResult<List<AppProductSpuRespVO>> getSpuList(@RequestParam("ids") Set<Long> ids) {
        List<ProductSpuDO> list = productSpuService.getSpuList(ids);
        if (CollUtil.isEmpty(list)) {
            return success(Collections.emptyList());
        }

        // 按 ID 批量读取也遵循商城详情、搜索的上架可见性。
        return success(convertList(list.stream()
                .filter(spu -> ProductSpuStatusEnum.isEnable(spu.getStatus())).toList(), this::toAppSpu));
    }

    @GetMapping("/page")
    @Operation(summary = "获得商品 SPU 分页", description = "按请求条件分页查询商品 SPU，返回记录列表和总数。")
    @PermitAll
    public CommonResult<PageResult<AppProductSpuRespVO>> getSpuPage(@Valid AppProductSpuPageReqVO pageVO) {
        PageResult<ProductSpuDO> pageResult = productSpuService.getSpuPage(pageVO);
        if (CollUtil.isEmpty(pageResult.getList())) {
            return success(PageResult.empty(pageResult.getTotal()));
        }

        return success(new PageResult<>(convertList(pageResult.getList(), this::toAppSpu), pageResult.getTotal()));
    }

    @GetMapping("/get-detail")
    @Operation(summary = "获得商品 SPU 明细", description = "根据请求标识查询指定商品 SPU的明细。")
    @Parameter(name = "id", description = "商品 SPU编号", required = true)
    @PermitAll
    public CommonResult<AppProductSpuDetailRespVO> getSpuDetail(@RequestParam("id") Long id) {
        // 获得商品 SPU
        ProductSpuDO spu = productSpuService.getSpu(id);
        if (spu == null) {
            throw exception(SPU_NOT_EXISTS);
        }
        if (!ProductSpuStatusEnum.isEnable(spu.getStatus())) {
            throw exception(SPU_NOT_ENABLE, MallLanguage.productName(spu.getTranslations(), spu.getName(), spu.getId()));
        }
        // 获得商品 SKU
        List<ProductSkuDO> skus = productSkuService.getSkuListBySpuId(spu.getId());

        // 增加浏览量
        productSpuService.updateBrowseCount(id, 1);
        // 保存浏览记录
        productBrowseHistoryService.createBrowseHistory(getLoginUserId(), id);

        AppProductSpuDetailRespVO spuVO = BeanUtils.toBean(spu, AppProductSpuDetailRespVO.class)
                .setName(MallLanguage.productName(spu.getTranslations(), spu.getName(), spu.getId()))
                .setIntroduction(MallLanguage.text(spu.getTranslations(), "introduction", spu.getIntroduction()))
                .setDescription(MallLanguage.text(spu.getTranslations(), "description", spu.getDescription()))
                .setSalesCount(spu.getSalesCount() + spu.getVirtualSalesCount())
                .setSkus(BeanUtils.toBean(skus, AppProductSpuDetailRespVO.Sku.class));
        if (!MallLanguage.CHINESE.equals(MallLanguage.current())) {
            localizeProperties(spuVO.getSkus());
        }
        return success(spuVO);
    }

    private AppProductSpuRespVO toAppSpu(ProductSpuDO spu) {
        return BeanUtils.toBean(spu, AppProductSpuRespVO.class)
                .setName(MallLanguage.productName(spu.getTranslations(), spu.getName(), spu.getId()))
                .setIntroduction(MallLanguage.text(spu.getTranslations(), "introduction", spu.getIntroduction()))
                .setSalesCount(spu.getSalesCount() + spu.getVirtualSalesCount());
    }

    private void localizeProperties(List<AppProductSpuDetailRespVO.Sku> skus) {
        Set<Long> valueIds = convertSetByFlatMap(skus, AppProductSpuDetailRespVO.Sku::getProperties,
                properties -> properties.stream().map(AppProductPropertyValueDetailRespVO::getValueId));
        Map<Long, ProductPropertyValueDetailRespDTO> translations = productPropertyApi.getPropertyValueMap(valueIds);
        for (AppProductSpuDetailRespVO.Sku sku : skus) {
            if (CollUtil.isEmpty(sku.getProperties())) {
                continue;
            }
            for (AppProductPropertyValueDetailRespVO property : sku.getProperties()) {
                ProductPropertyValueDetailRespDTO detail = translations.get(property.getValueId());
                property.setPropertyName(MallLanguage.propertyName(detail == null ? null : detail.getPropertyTranslations(),
                        property.getPropertyName(), property.getPropertyId()));
                property.setValueName(MallLanguage.valueName(detail == null ? null : detail.getValueTranslations(),
                        property.getValueName(), property.getValueId()));
            }
        }
    }

}
