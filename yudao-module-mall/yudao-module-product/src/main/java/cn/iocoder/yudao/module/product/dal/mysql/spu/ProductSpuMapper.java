package cn.iocoder.yudao.module.product.dal.mysql.spu;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.framework.mybatis.core.type.IntegerListTypeHandler;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuPageReqVO;
import cn.iocoder.yudao.module.product.controller.app.spu.vo.AppProductSpuPageReqVO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import cn.iocoder.yudao.module.product.enums.ProductConstants;
import cn.iocoder.yudao.module.product.enums.spu.ProductSpuStatusEnum;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import org.apache.ibatis.annotations.*;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Mapper
public interface ProductSpuMapper extends BaseMapperX<ProductSpuDO> {

    /**
     * 锁定同一来源编号的商品并判断是否重复；共享平台同时覆盖尚未绑定配置的旧商品。
     */
    default boolean existsDuplicateSourceForUpdate(String sourceProductId, Collection<Long> platformIds,
                                                   String sharedPlatformCode) {
        return !selectList(new LambdaQueryWrapperX<ProductSpuDO>()
                .eq(ProductSpuDO::getSourceProductId, sourceProductId)
                .and(query -> query.in(ProductSpuDO::getSourcePlatformId, platformIds)
                        .or(sharedPlatformCode != null)
                        .eq(sharedPlatformCode != null, ProductSpuDO::getSourcePlatformCode, sharedPlatformCode))
                .last("FOR UPDATE")).isEmpty();
    }

    default List<ProductSpuDO> selectBatchIdsForUpdate(Collection<Long> ids) {
        return selectList(new LambdaQueryWrapperX<ProductSpuDO>()
                .in(ProductSpuDO::getId, ids)
                .orderByAsc(ProductSpuDO::getId)
                .last("FOR UPDATE"));
    }

    default int updateStatus(Long id, Integer status) {
        return update(new ProductSpuDO(), new LambdaUpdateWrapper<ProductSpuDO>()
                .eq(ProductSpuDO::getId, id)
                .set(ProductSpuDO::getStatus, status));
    }

    default void clearLocalDeliveryStore(Long id) {
        update(new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<ProductSpuDO>()
                .eq(ProductSpuDO::getId, id)
                .set(ProductSpuDO::getLocalDeliveryStoreId, null));
    }

    /**
     * 查询商品 SPU（包含已删除）
     * 注意：使用 @Results 手动指定 typeHandler，否则 @Select 不会应用 autoResultMap 解析 JSON 字段
     */
    @Select("SELECT * FROM product_spu WHERE id = #{id}")
    @Results({
            @Result(column = "slider_pic_urls", property = "sliderPicUrls", typeHandler = JacksonTypeHandler.class),
            @Result(column = "delivery_types", property = "deliveryTypes", typeHandler = IntegerListTypeHandler.class),
            @Result(column = "translations", property = "translations", typeHandler = JacksonTypeHandler.class),
    })
    ProductSpuDO selectByIdIncludeDeleted(@Param("id") Long id);

    /**
     * 获取商品 SPU 分页列表数据
     *
     * @param reqVO 分页请求参数
     * @return 商品 SPU 分页列表数据
     */
    default PageResult<ProductSpuDO> selectPage(ProductSpuPageReqVO reqVO) {
        Integer tabType = reqVO.getTabType();
        LambdaQueryWrapperX<ProductSpuDO> queryWrapper = new LambdaQueryWrapperX<ProductSpuDO>()
                .likeIfPresent(ProductSpuDO::getName, reqVO.getName())
                .eqIfPresent(ProductSpuDO::getCategoryId, reqVO.getCategoryId())
                .eqIfPresent(ProductSpuDO::getSourceType, reqVO.getSourceType())
                .eqIfPresent(ProductSpuDO::getSourcePlatformCode, reqVO.getSourcePlatformCode())
                .betweenIfPresent(ProductSpuDO::getCreateTime, reqVO.getCreateTime())
                .orderByDesc(ProductSpuDO::getSort)
                .orderByDesc(ProductSpuDO::getId);
        appendTabQuery(tabType, queryWrapper);
        return selectPage(reqVO, queryWrapper);
    }

    /**
     * 查询触发警戒库存的 SPU 数量
     *
     * @return 触发警戒库存的 SPU 数量
     */
    default Long selectCount() {
        LambdaQueryWrapperX<ProductSpuDO> queryWrapper = new LambdaQueryWrapperX<>();
        // 库存小于等于警戒库存
        queryWrapper.le(ProductSpuDO::getStock, ProductConstants.ALERT_STOCK)
                // 如果库存触发警戒库存且状态为回收站的话则不计入触发警戒库存的个数
                .notIn(ProductSpuDO::getStatus, ProductSpuStatusEnum.RECYCLE.getStatus());
        return selectCount(queryWrapper);
    }

    /**
     * 获得商品 SPU 分页，提供给用户 App 使用
     */
    default PageResult<ProductSpuDO> selectPage(AppProductSpuPageReqVO pageReqVO, Set<Long> categoryIds) {
        LambdaQueryWrapperX<ProductSpuDO> query = new LambdaQueryWrapperX<ProductSpuDO>()
                .inIfPresent(ProductSpuDO::getCategoryId, categoryIds);
        if (StrUtil.isNotBlank(pageReqVO.getKeyword())) {
            if (MallLanguage.CHINESE.equals(MallLanguage.current())) {
                query.like(ProductSpuDO::getName, pageReqVO.getKeyword());
            } else {
                // 搜索使用与当前语言展示相同的商品名称和回退规则。
                query.apply("LOWER(CASE "
                                + "WHEN JSON_TYPE(JSON_EXTRACT(translations, {2})) = 'STRING' "
                                + "AND JSON_UNQUOTE(JSON_EXTRACT(translations, {2})) REGEXP '[^[:space:]]' "
                                + "THEN JSON_UNQUOTE(JSON_EXTRACT(translations, {2})) "
                                + "WHEN {3} <> 'en' OR name NOT REGEXP {0} THEN name ELSE CONCAT('Product #', id) END) LIKE LOWER({1})",
                        "\\p{Han}", "%" + pageReqVO.getKeyword() + "%",
                        "$." + MallLanguage.current() + ".name", MallLanguage.current());
            }
        }
        // 上架状态 且有库存
        query.eq(ProductSpuDO::getStatus, ProductSpuStatusEnum.ENABLE.getStatus());

        // 排序逻辑
        Boolean sortAsc = pageReqVO.getSortAsc() != null ? pageReqVO.getSortAsc() : Boolean.TRUE;
        if (Objects.equals(pageReqVO.getSortField(), AppProductSpuPageReqVO.SORT_FIELD_SALES_COUNT)) {
            query.last(String.format(" ORDER BY (sales_count + virtual_sales_count) %s, sort DESC, id DESC",
                    sortAsc ? "ASC" : "DESC"));
        } else if (Objects.equals(pageReqVO.getSortField(), AppProductSpuPageReqVO.SORT_FIELD_PRICE)) {
            query.orderBy(true, sortAsc, ProductSpuDO::getPrice)
                    .orderByDesc(ProductSpuDO::getSort).orderByDesc(ProductSpuDO::getId);
        } else if (Objects.equals(pageReqVO.getSortField(), AppProductSpuPageReqVO.SORT_FIELD_CREATE_TIME)) {
            query.orderBy(true, sortAsc, ProductSpuDO::getCreateTime)
                    .orderByDesc(ProductSpuDO::getSort).orderByDesc(ProductSpuDO::getId);
        } else {
            query.orderByDesc(ProductSpuDO::getSort).orderByDesc(ProductSpuDO::getId);
        }
        return selectPage(pageReqVO, query);
    }

    /**
     * 更新商品 SPU 库存
     *
     * @param id        商品 SPU 编号
     * @param incrCount 增加的库存数量
     */
    default void updateStock(Long id, Integer incrCount) {
        // 拼接 SQL
        if (incrCount == 0) {
            return;
        }
        String sql;
        if (incrCount > 0) {
            sql = " stock = stock + " + incrCount + ", sales_count = sales_count - " + incrCount;
        } else {
            sql = " stock = stock - " + Math.abs(incrCount) + ", sales_count = sales_count + " + Math.abs(incrCount);
        }
        // 执行更新
        LambdaUpdateWrapper<ProductSpuDO> updateWrapper = new LambdaUpdateWrapper<ProductSpuDO>()
                .setSql(sql)
                .eq(ProductSpuDO::getId, id);
        update(null, updateWrapper);
    }

    /**
     * 添加后台 Tab 选项的查询条件
     *
     * @param tabType 标签类型
     * @param query   查询条件
     */
    static void appendTabQuery(Integer tabType, LambdaQueryWrapperX<ProductSpuDO> query) {
        // 出售中商品
        if (ObjectUtil.equals(ProductSpuPageReqVO.FOR_SALE, tabType)) {
            query.eqIfPresent(ProductSpuDO::getStatus, ProductSpuStatusEnum.ENABLE.getStatus());
        }
        // 仓储中商品
        if (ObjectUtil.equals(ProductSpuPageReqVO.IN_WAREHOUSE, tabType)) {
            query.eqIfPresent(ProductSpuDO::getStatus, ProductSpuStatusEnum.DISABLE.getStatus());
        }
        // 已售空商品
        if (ObjectUtil.equals(ProductSpuPageReqVO.SOLD_OUT, tabType)) {
            query.eqIfPresent(ProductSpuDO::getStock, 0);
        }
        // 警戒库存
        if (ObjectUtil.equals(ProductSpuPageReqVO.ALERT_STOCK, tabType)) {
            query.le(ProductSpuDO::getStock, ProductConstants.ALERT_STOCK)
                    // 如果库存触发警戒库存且状态为回收站的话则不在警戒库存列表展示
                    .notIn(ProductSpuDO::getStatus, ProductSpuStatusEnum.RECYCLE.getStatus());
        }
        // 回收站
        if (ObjectUtil.equals(ProductSpuPageReqVO.RECYCLE_BIN, tabType)) {
            query.eqIfPresent(ProductSpuDO::getStatus, ProductSpuStatusEnum.RECYCLE.getStatus());
        }
    }

    /**
     * 按筛选条件 + Tab 统计商品 SPU 数量（用于带筛选的 tab count）
     *
     * @param reqVO   筛选条件（name/categoryId/createTime）
     * @param tabType Tab 标签类型
     * @return 数量
     */
    default Long selectCountByTab(ProductSpuPageReqVO reqVO, Integer tabType) {
        LambdaQueryWrapperX<ProductSpuDO> queryWrapper = new LambdaQueryWrapperX<ProductSpuDO>()
                .likeIfPresent(ProductSpuDO::getName, reqVO.getName())
                .eqIfPresent(ProductSpuDO::getCategoryId, reqVO.getCategoryId())
                .eqIfPresent(ProductSpuDO::getSourceType, reqVO.getSourceType())
                .eqIfPresent(ProductSpuDO::getSourcePlatformCode, reqVO.getSourcePlatformCode())
                .betweenIfPresent(ProductSpuDO::getCreateTime, reqVO.getCreateTime());
        appendTabQuery(tabType, queryWrapper);
        return selectCount(queryWrapper);
    }

    /**
     * 根据第三方平台商品编号查询第一条未删除 SPU（租户隔离由 MyBatis-Plus 自动注入）
     */
    default ProductSpuDO selectFirstBySourceProductId(String sourceProductId) {
        return selectOne(new LambdaQueryWrapperX<ProductSpuDO>()
                .eq(ProductSpuDO::getSourceProductId, sourceProductId)
                .orderByDesc(ProductSpuDO::getId)
                .last("LIMIT 1"));
    }

    /**
     * 更新商品 SPU 浏览量
     *
     * @param id        商品 SPU 编号
     * @param incrCount 增加的数量
     */
    default void updateBrowseCount(Long id, int incrCount) {
        LambdaUpdateWrapper<ProductSpuDO> updateWrapper = new LambdaUpdateWrapper<ProductSpuDO>()
                .setSql(" browse_count = browse_count +" + incrCount)
                .eq(ProductSpuDO::getId, id);
        update(null, updateWrapper);
    }

}
