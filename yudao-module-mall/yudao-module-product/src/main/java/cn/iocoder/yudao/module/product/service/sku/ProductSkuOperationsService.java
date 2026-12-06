package cn.iocoder.yudao.module.product.service.sku;

import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.module.product.api.sku.dto.ProductSkuUpdateStockReqDTO.EventType;
import cn.iocoder.yudao.module.product.dal.dataobject.sku.ProductSkuDO;
import cn.iocoder.yudao.module.product.dal.dataobject.sku.ProductSkuStockLogDO;
import cn.iocoder.yudao.module.product.dal.mysql.sku.ProductSkuMapper;
import cn.iocoder.yudao.module.product.dal.mysql.sku.ProductSkuStockLogMapper;
import cn.iocoder.yudao.module.product.dal.mysql.sku.ProductSkuOperationsMapper;
import cn.iocoder.yudao.module.product.dal.dataobject.category.ProductCategoryDO;
import cn.iocoder.yudao.module.product.controller.admin.category.vo.ProductCategoryListReqVO;
import cn.iocoder.yudao.module.product.service.category.ProductCategoryService;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Value;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.BAD_REQUEST;
import static cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder.getRequiredTenantId;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.SPU_NOT_EXISTS;
import org.springframework.stereotype.Service;

import static cn.iocoder.yudao.module.product.controller.admin.sku.vo.ProductSkuOperationsModels.*;

@Service
public class ProductSkuOperationsService {
    @Resource
    private ProductSkuOperationsMapper operationsMapper;
    @Resource
    private ProductSkuMapper skuMapper;
    @Resource
    private ProductSkuStockLogMapper stockLogMapper;
    @Resource
    private ProductCategoryService categoryService;
    @Resource
    private SecurityFrameworkService security;
    @Value("${yudao.product.stock-log.coverage-start-at:}")
    private String coverageStartAt;

    public List<CategoryRow> lowStockCategories() {
        return categoryService.getCategoryList(new ProductCategoryListReqVO()).stream()
                .map(category -> new CategoryRow(category.getId(), category.getParentId(), category.getName())).toList();
    }

    public LowStockPage lowStock(LowStockQuery query) {
        Set<Long> categoryIds = new LinkedHashSet<>();
        if (query.getCategoryId() != null) {
            List<ProductCategoryDO> categories = categoryService.getCategoryList(new ProductCategoryListReqVO());
            if (categories.stream().noneMatch(category -> query.getCategoryId().equals(category.getId()))) {
                return new LowStockPage(List.of(), 0, query.getThreshold());
            }
            categoryIds.add(query.getCategoryId());
            boolean added;
            do {
                added = false;
                for (ProductCategoryDO category : categories) {
                    if (categoryIds.contains(category.getParentId())) {
                        added |= categoryIds.add(category.getId());
                    }
                }
            } while (added);
        }
        query.setSpuName(trimmed(query.getSpuName()));
        query.setBarCode(trimmed(query.getBarCode()));
        Page<LowStockRow> page = operationsMapper.selectLowStock(
                new Page<>(query.getPageNo(), query.getPageSize()), getRequiredTenantId(), query, categoryIds);
        return new LowStockPage(page.getRecords(), page.getTotal(), query.getThreshold());
    }

    public StockLogPage stockLogs(StockLogQuery query) {
        if (query.getStartTime() != null && query.getEndTime() != null
                && !query.getStartTime().isBefore(query.getEndTime())) {
            throw exception(BAD_REQUEST);
        }
        if (skuMapper.selectById(query.getSkuId()) == null
                && stockLogMapper.selectCount(ProductSkuStockLogDO::getSkuId, query.getSkuId()) == 0) {
            throw exception(SPU_NOT_EXISTS);
        }
        var page = stockLogMapper.selectPage(query, new LambdaQueryWrapperX<ProductSkuStockLogDO>()
                .eq(ProductSkuStockLogDO::getSkuId, query.getSkuId())
                .eqIfPresent(ProductSkuStockLogDO::getEventType,
                        query.getEventType() == null ? null : query.getEventType().getCode())
                .geIfPresent(ProductSkuStockLogDO::getCreateTime, query.getStartTime())
                .ltIfPresent(ProductSkuStockLogDO::getCreateTime, query.getEndTime())
                .orderByDesc(ProductSkuStockLogDO::getCreateTime, ProductSkuStockLogDO::getId));
        boolean order = security.hasPermission("trade:order:query");
        boolean afterSale = security.hasPermission("trade:after-sale:query");
        return new StockLogPage(page.getList().stream().map(log -> new StockLogRow(
                log.getId(), log.getSkuId(), log.getSpuId(), log.getCreateTime(),
                EventType.values()[log.getEventType() - 1], log.getDelta(), log.getStockBefore(), log.getStockAfter(),
                order ? log.getOrderId() : null, order ? log.getOrderNo() : null, order ? log.getOrderItemId() : null,
                afterSale ? log.getAfterSaleId() : null, afterSale ? log.getAfterSaleNo() : null,
                afterSale ? log.getAfterSaleWay() : null)).toList(), page.getTotal(),
                coverageStartAt.isBlank() ? null : LocalDateTime.parse(coverageStartAt));
    }

    private static String trimmed(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

}
