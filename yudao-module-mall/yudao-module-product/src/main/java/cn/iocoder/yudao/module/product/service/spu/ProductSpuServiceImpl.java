package cn.iocoder.yudao.module.product.service.spu;

import cn.hutool.core.collection.CollUtil;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.product.dal.mysql.source.ProductSourcePlatformMapper;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.collection.CollectionUtils;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.product.controller.admin.category.vo.ProductCategoryListReqVO;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSkuSaveReqVO;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuPageReqVO;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuSaveReqVO;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuUpdateStatusReqVO;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuBatchUpdateStatusReqVO;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuBatchUpdateStatusRespVO;
import cn.iocoder.yudao.module.product.controller.app.spu.vo.AppProductSpuPageReqVO;
import cn.iocoder.yudao.module.product.dal.dataobject.category.ProductCategoryDO;
import cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourcePlatformDO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import cn.iocoder.yudao.module.product.dal.mysql.spu.ProductSpuMapper;
import cn.iocoder.yudao.module.product.enums.source.ProductSourcePlatformEnum;
import cn.iocoder.yudao.module.product.enums.source.ProductSourceTypeEnum;
import cn.iocoder.yudao.module.product.enums.spu.ProductSpuStatusEnum;
import cn.iocoder.yudao.module.product.framework.source.util.SourceUrlValidator;
import cn.iocoder.yudao.module.product.service.brand.ProductBrandService;
import cn.iocoder.yudao.module.product.service.category.ProductCategoryService;
import cn.iocoder.yudao.module.product.service.sku.ProductSkuService;
import cn.iocoder.yudao.module.product.service.source.ProductSourcePlatformService;
import cn.iocoder.yudao.module.trade.api.delivery.LocalDeliveryStoreApi;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import com.google.common.collect.Maps;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.util.*;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.*;
import static cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.module.product.dal.dataobject.category.ProductCategoryDO.CATEGORY_LEVEL;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.*;

/**
 * 商品 SPU Service 实现类
 *
 * @author 芋道源码
 */
@Service
@Validated
@Slf4j
public class ProductSpuServiceImpl implements ProductSpuService {

    @Resource
    private ProductSpuMapper productSpuMapper;

    @Resource
    @Lazy // 循环依赖，避免报错
    private ProductSkuService productSkuService;
    @Resource
    private ProductBrandService brandService;
    @Resource
    private ProductCategoryService categoryService;
    @Resource
    private ProductSourcePlatformService sourcePlatformService;
    @Resource
    private ProductSourcePlatformMapper sourcePlatformMapper;

    @Resource
    @Lazy
    private LocalDeliveryStoreApi localDeliveryStoreApi;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long createSpu(ProductSpuSaveReqVO createReqVO) {
        // 校验分类、品牌
        validateCategory(createReqVO.getCategoryId());
        brandService.validateProductBrand(createReqVO.getBrandId());
        // 校验 SKU
        List<ProductSkuSaveReqVO> skuSaveReqList = createReqVO.getSkus();
        productSkuService.validateSkuList(skuSaveReqList, createReqVO.getSpecType());

        ProductSpuDO spu = BeanUtils.toBean(createReqVO, ProductSpuDO.class);
        validateLocalDelivery(spu);
        initAndValidateSource(spu);
        // 初始化 SPU 中 SKU 相关属性
        boolean sourced = isSourced(spu) || skuSaveReqList.stream().anyMatch(s -> StrUtil.isNotBlank(s.getSourceSkuId()));
        if (sourced) {
            spu.setSourceType(ProductSourceTypeEnum.THIRD_PARTY.getType());
            checkDuplicateSource(spu);
            skuSaveReqList.forEach(sku -> sku.setStock(0));
        }
        initSpuFromSkus(spu, skuSaveReqList);
        if (sourced) {
            spu.setStatus(ProductSpuStatusEnum.DISABLE.getStatus());
        }
        // 插入 SPU
        productSpuMapper.insert(spu);
        // 插入 SKU
        productSkuService.createSkuList(spu.getId(), skuSaveReqList);
        // 返回
        return spu.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateSpu(ProductSpuSaveReqVO updateReqVO) {
        // 校验 SPU 是否存在
        ProductSpuDO spu = productSpuMapper.selectBatchIdsForUpdate(List.of(updateReqVO.getId())).stream()
                .findFirst().orElseThrow(() -> exception(SPU_NOT_EXISTS));
        // 校验分类、品牌
        validateCategory(updateReqVO.getCategoryId());
        brandService.validateProductBrand(updateReqVO.getBrandId());
        // 校验SKU
        List<ProductSkuSaveReqVO> skuSaveReqList = updateReqVO.getSkus();
        productSkuService.validateSkuList(skuSaveReqList, updateReqVO.getSpecType());

        // 更新 SPU
        ProductSpuDO updateObj = BeanUtils.toBean(updateReqVO, ProductSpuDO.class).setStatus(null);
        validateLocalDelivery(updateObj);
        initAndValidateSource(updateObj);
        if (isSourced(spu) != isSourced(updateObj)
                || !Objects.equals(spu.getSourcePlatformId(), updateObj.getSourcePlatformId())
                || !Objects.equals(StrUtil.blankToDefault(spu.getSourceProductId(), ""), StrUtil.blankToDefault(updateObj.getSourceProductId(), ""))
                || (!isSourced(spu) && skuSaveReqList.stream().anyMatch(s -> StrUtil.isNotBlank(s.getSourceSkuId())))) {
            throw exception(SPU_SOURCE_CHANGE);
        }
        if (isSourced(spu)) {
            updateObj.setSourceType(ProductSourceTypeEnum.THIRD_PARTY.getType());
        }
        productSkuService.updateSkuList(updateObj.getId(), skuSaveReqList);
        initSpuFromSkus(updateObj, skuSaveReqList);
        updateObj.setStatus(null).setSalesCount(null).setBrowseCount(null);
        productSpuMapper.updateById(updateObj);
        if (updateObj.getLocalDeliveryStoreId() == null && spu.getLocalDeliveryStoreId() != null) {
            productSpuMapper.clearLocalDeliveryStore(spu.getId());
        }
    }

    private static boolean isSourced(ProductSpuDO spu) {
        return Objects.equals(spu.getSourceType(), ProductSourceTypeEnum.THIRD_PARTY.getType())
                || spu.getSourcePlatformId() != null || StrUtil.isNotBlank(spu.getSourceProductId())
                || StrUtil.isNotBlank(spu.getSourceUrl()) || StrUtil.isNotBlank(spu.getSourcePlatformCode());
    }

    private void checkDuplicateSource(ProductSpuDO spu) {
        if (spu.getSourcePlatformId() == null && ProductSourcePlatformEnum.ALIBABA_1688.getCode().equals(spu.getSourcePlatformCode())) {
            throw exception(SPU_SOURCE_CHANGE);
        }
        if (spu.getSourcePlatformId() == null || StrUtil.isBlank(spu.getSourceProductId())) {
            return; // 无稳定来源编号的手工来源，仍按零库存下架处理
        }
        // 仅 1688 的 offerId 跨配置唯一；generic 可能来自完全不同的供应商，仍按配置隔离。
        boolean alibaba = ProductSourcePlatformEnum.ALIBABA_1688.getCode().equals(spu.getSourcePlatformCode());
        var locks = new LambdaQueryWrapperX<ProductSourcePlatformDO>();
        if (alibaba) {
            locks.eq(ProductSourcePlatformDO::getPlatformCode, ProductSourcePlatformEnum.ALIBABA_1688.getCode());
        } else {
            locks.eq(ProductSourcePlatformDO::getId, spu.getSourcePlatformId());
        }
        var accounts = sourcePlatformMapper.selectList(locks.orderByAsc(ProductSourcePlatformDO::getId).last("FOR UPDATE"));
        if (accounts.stream().noneMatch(a -> Objects.equals(a.getId(), spu.getSourcePlatformId())
                && Objects.equals(a.getPlatformCode(), spu.getSourcePlatformCode()))) {
            throw exception(SPU_SOURCE_CHANGE);
        }
        List<Long> accountIds = duplicateScope(spu, accounts);
        var duplicates = new LambdaQueryWrapperX<ProductSpuDO>()
                .eq(ProductSpuDO::getSourceProductId, spu.getSourceProductId())
                .and(q -> q.in(ProductSpuDO::getSourcePlatformId, accountIds)
                        .or(alibaba).eq(alibaba, ProductSpuDO::getSourcePlatformCode, ProductSourcePlatformEnum.ALIBABA_1688.getCode()));
        if (!productSpuMapper.selectList(duplicates.last("FOR UPDATE")).isEmpty()) {
            throw exception(SPU_SOURCE_DUPLICATE);
        }
    }

    static List<Long> duplicateScope(ProductSpuDO spu, List<ProductSourcePlatformDO> accounts) {
        if (!ProductSourcePlatformEnum.ALIBABA_1688.getCode().equals(spu.getSourcePlatformCode())) {
            return List.of(spu.getSourcePlatformId());
        }
        return accounts.stream().filter(a -> Objects.equals(a.getPlatformCode(), spu.getSourcePlatformCode()))
                .map(ProductSourcePlatformDO::getId).toList();
    }

    private void validateLocalDelivery(ProductSpuDO spu) {
        if (CollUtil.contains(spu.getDeliveryTypes(), DeliveryTypeEnum.LOCAL.getType())) {
            localDeliveryStoreApi.validateLocalDeliveryStore(spu.getLocalDeliveryStoreId());
        } else {
            spu.setLocalDeliveryStoreId(null);
        }
    }

    /**
     * 校验并补全商品来源与溯源 URL 字段
     */
    private void initAndValidateSource(ProductSpuDO spu) {
        if (spu.getSourceType() == null) {
            spu.setSourceType(StrUtil.isNotBlank(spu.getSourceUrl()) || spu.getSourcePlatformId() != null
                    ? ProductSourceTypeEnum.THIRD_PARTY.getType()
                    : ProductSourceTypeEnum.OWN.getType());
        }
        if (StrUtil.isNotBlank(spu.getSourceUrl())) {
            SourceUrlValidator.validateHttpUrlSyntax(spu.getSourceUrl());
            if (StrUtil.isBlank(spu.getSourceProductId())) {
                spu.setSourceProductId(SourceUrlValidator.extractProductId(spu.getSourcePlatformCode(), spu.getSourceUrl()));
            }
        }
        if (spu.getSourcePlatformId() != null) {
            ProductSourcePlatformDO platform = sourcePlatformService.validatePlatformExists(spu.getSourcePlatformId());
            if (platform != null) {
                spu.setSourcePlatformCode(platform.getPlatformCode());
            }
        }
    }

    /**
     * 基于 SKU 的信息，初始化 SPU 的信息
     * 主要是计数相关的字段，例如说市场价、最大最小价、库存等等
     *
     * @param spu  商品 SPU
     * @param skus 商品 SKU 数组
     */
    private void initSpuFromSkus(ProductSpuDO spu, List<ProductSkuSaveReqVO> skus) {
        // sku 单价最低的商品的价格
        spu.setPrice(getMinValue(skus, ProductSkuSaveReqVO::getPrice));
        // sku 单价最低的商品的市场价格
        spu.setMarketPrice(getMinValue(skus, ProductSkuSaveReqVO::getMarketPrice));
        // sku 单价最低的商品的成本价格
        spu.setCostPrice(getMinValue(skus, ProductSkuSaveReqVO::getCostPrice));
        // skus 库存总数
        spu.setStock(getSumValue(skus, ProductSkuSaveReqVO::getStock, Math::addExact));
        // 若是 spu 已有状态则不处理
        if (spu.getStatus() == null) {
            spu.setStatus(ProductSpuStatusEnum.ENABLE.getStatus()); // 默认状态为上架
            spu.setSalesCount(0); // 默认商品销量
            spu.setBrowseCount(0); // 默认商品浏览量
        }
    }

    /**
     * 校验商品分类是否合法
     *
     * @param id 商品分类编号
     */
    private void validateCategory(Long id) {
        categoryService.validateCategory(id);
        // 校验层级
        if (categoryService.getCategoryLevel(id) < CATEGORY_LEVEL) {
            throw exception(SPU_SAVE_FAIL_CATEGORY_LEVEL_ERROR);
        }
    }

    @Override
    public List<ProductSpuDO> validateSpuList(Collection<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            return Collections.emptyList();
        }
        // 获得商品信息
        List<ProductSpuDO> list = productSpuMapper.selectByIds(ids);
        Map<Long, ProductSpuDO> spuMap = CollectionUtils.convertMap(list, ProductSpuDO::getId);
        // 校验
        ids.forEach(id -> {
            ProductSpuDO spu = spuMap.get(id);
            if (spu == null) {
                throw exception(SPU_NOT_EXISTS);
            }
            if (!ProductSpuStatusEnum.isEnable(spu.getStatus())) {
                throw exception(SPU_NOT_ENABLE, spu.getName());
            }
        });
        return list;
    }

    @Override
    public void updateBrowseCount(Long id, int incrCount) {
        productSpuMapper.updateBrowseCount(id , incrCount);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteSpu(Long id) {
        // 校验存在
        validateSpuExists(id);
        // 校验商品状态不是回收站不能删除
        ProductSpuDO spuDO = productSpuMapper.selectById(id);
        // 判断 SPU 状态是否为回收站
        if (ObjectUtil.notEqual(spuDO.getStatus(), ProductSpuStatusEnum.RECYCLE.getStatus())) {
            throw exception(SPU_NOT_RECYCLE);
        }
        // TODO 芋艿：【可选】参与活动中的商品，不允许删除？？？

        // 删除 SPU
        productSpuMapper.deleteById(id);
        // 删除关联的 SKU
        productSkuService.deleteSkuBySpuId(id);
    }

    private ProductSpuDO validateSpuExists(Long id) {
        ProductSpuDO spuDO = productSpuMapper.selectById(id);
        if (spuDO == null) {
            throw exception(SPU_NOT_EXISTS);
        }
        return spuDO;
    }

    @Override
    public ProductSpuDO getSpu(Long id) {
        return productSpuMapper.selectById(id);
    }

    @Override
    public ProductSpuDO getSpu(Long id, boolean includeDeleted) {
        if (includeDeleted) {
            return productSpuMapper.selectByIdIncludeDeleted(id);
        }
        return getSpu(id);
    }

    @Override
    public List<ProductSpuDO> getSpuList(Collection<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            return Collections.emptyList();
        }
        Map<Long, ProductSpuDO> spuMap = convertMap(productSpuMapper.selectByIds(ids), ProductSpuDO::getId);
        // 需要按照 ids 顺序返回。例如说：店铺装修选择了 [3, 1, 2] 三个商品，返回结果还是 [3, 1, 2]  这样的顺序
        return convertList(ids, spuMap::get);
    }

    @Override
    public List<ProductSpuDO> getSpuListByStatus(Integer status) {
        return productSpuMapper.selectList(ProductSpuDO::getStatus, status);
    }

    @Override
    public PageResult<ProductSpuDO> getSpuPage(ProductSpuPageReqVO pageReqVO) {
        return productSpuMapper.selectPage(pageReqVO);
    }

    @Override
    public PageResult<ProductSpuDO> getSpuPage(AppProductSpuPageReqVO pageReqVO) {
        // 查找时，如果查找某个分类编号，则包含它的子分类。因为顶级分类不包含商品
        Set<Long> categoryIds = new HashSet<>();
        if (pageReqVO.getCategoryId() != null && pageReqVO.getCategoryId() > 0) {
            categoryIds.add(pageReqVO.getCategoryId());
            List<ProductCategoryDO> categoryChildren = categoryService.getCategoryList(new ProductCategoryListReqVO()
                    .setStatus(CommonStatusEnum.ENABLE.getStatus()).setParentId(pageReqVO.getCategoryId()));
            categoryIds.addAll(convertList(categoryChildren, ProductCategoryDO::getId));
        }
        if (CollUtil.isNotEmpty(pageReqVO.getCategoryIds())) {
            categoryIds.addAll(pageReqVO.getCategoryIds());
            List<ProductCategoryDO> categoryChildren = categoryService.getCategoryList(new ProductCategoryListReqVO()
                    .setStatus(CommonStatusEnum.ENABLE.getStatus()).setParentIds(pageReqVO.getCategoryIds()));
            categoryIds.addAll(convertList(categoryChildren, ProductCategoryDO::getId));
        }
        // 分页查询
        return productSpuMapper.selectPage(pageReqVO, categoryIds);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateSpuStock(Map<Long, Integer> stockIncrCounts) {
        stockIncrCounts.forEach((id, incCount) -> productSpuMapper.updateStock(id, incCount));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateSpuStatus(ProductSpuUpdateStatusReqVO updateReqVO) {
        // 校验存在
        ProductSpuDO spu = productSpuMapper.selectBatchIdsForUpdate(List.of(updateReqVO.getId())).stream()
                .findFirst().orElseThrow(() -> exception(SPU_NOT_EXISTS));
        if (ProductSpuStatusEnum.isEnable(updateReqVO.getStatus()) && isSourced(spu)) {
            var skus = productSkuService.getSkuListBySpuId(spu.getId());
            if (!Objects.equals(updateReqVO.getConfirmedLocalStock(), spu.getStock())
                    || spu.getStock() == null || spu.getStock() <= 0 || CollUtil.isEmpty(skus)
                    || skus.stream().anyMatch(s -> s.getStock() == null || s.getStock() < 0
                        || s.getPrice() == null || s.getPrice() <= 0)
                    || skus.stream().mapToLong(s -> s.getStock()).sum() != spu.getStock()) {
                throw exception(SPU_SOURCE_REVIEW);
            }
        }
        // TODO 芋艿：【可选】参与活动中的商品，不允许下架？？？

        // 更新状态
        productSpuMapper.updateStatus(updateReqVO.getId(), updateReqVO.getStatus());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProductSpuBatchUpdateStatusRespVO batchUpdateSpuStatus(ProductSpuBatchUpdateStatusReqVO reqVO) {
        List<Long> ids = reqVO.getIds().stream().distinct().sorted().toList();
        List<ProductSpuDO> spus = productSpuMapper.selectBatchIdsForUpdate(ids);
        if (spus.size() != ids.size()) {
            throw exception(SPU_NOT_EXISTS);
        }
        if (spus.stream().anyMatch(spu -> Objects.equals(spu.getStatus(), ProductSpuStatusEnum.RECYCLE.getStatus()))) {
            throw exception(SPU_BATCH_RECYCLED);
        }
        if (ProductSpuStatusEnum.isEnable(reqVO.getStatus()) && spus.stream().anyMatch(spu ->
                !ProductSpuStatusEnum.isEnable(spu.getStatus()) && isSourced(spu))) {
            throw exception(SPU_SOURCE_REVIEW);
        }
        List<Long> updatedIds = new ArrayList<>();
        for (ProductSpuDO spu : spus) {
            if (!Objects.equals(spu.getStatus(), reqVO.getStatus())) {
                if (productSpuMapper.updateStatus(spu.getId(), reqVO.getStatus()) != 1) {
                    throw exception(SPU_NOT_EXISTS);
                }
                updatedIds.add(spu.getId());
            }
        }
        log.info("[batchUpdateSpuStatus][管理员({}) 目标状态({}) 已更新商品({})]",
                getLoginUserId(), reqVO.getStatus(), updatedIds);
        return new ProductSpuBatchUpdateStatusRespVO()
                .setUpdatedCount(updatedIds.size()).setUnchangedCount(ids.size() - updatedIds.size());
    }

    @Override
    public Map<Integer, Long> getTabsCount(ProductSpuPageReqVO reqVO) {
        Map<Integer, Long> counts = Maps.newLinkedHashMapWithExpectedSize(5);
        // 每个 tab 的数量 = 筛选条件（name/categoryId/createTime）+ 该 tab 的状态/库存条件
        counts.put(ProductSpuPageReqVO.FOR_SALE,
                productSpuMapper.selectCountByTab(reqVO, ProductSpuPageReqVO.FOR_SALE));
        counts.put(ProductSpuPageReqVO.IN_WAREHOUSE,
                productSpuMapper.selectCountByTab(reqVO, ProductSpuPageReqVO.IN_WAREHOUSE));
        counts.put(ProductSpuPageReqVO.SOLD_OUT,
                productSpuMapper.selectCountByTab(reqVO, ProductSpuPageReqVO.SOLD_OUT));
        counts.put(ProductSpuPageReqVO.ALERT_STOCK,
                productSpuMapper.selectCountByTab(reqVO, ProductSpuPageReqVO.ALERT_STOCK));
        counts.put(ProductSpuPageReqVO.RECYCLE_BIN,
                productSpuMapper.selectCountByTab(reqVO, ProductSpuPageReqVO.RECYCLE_BIN));
        return counts;
    }

    @Override
    public Long getSpuCountByCategoryId(Long categoryId) {
        return productSpuMapper.selectCount(ProductSpuDO::getCategoryId, categoryId);
    }

}
