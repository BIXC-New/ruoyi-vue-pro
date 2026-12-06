package cn.iocoder.yudao.module.product.dal.mysql.sku;

import cn.iocoder.yudao.module.product.controller.admin.sku.vo.ProductSkuOperationsModels.LowStockQuery;
import cn.iocoder.yudao.module.product.controller.admin.sku.vo.ProductSkuOperationsModels.LowStockRow;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;

import java.util.Set;

@Mapper
public interface ProductSkuOperationsMapper {
    @Select("""
            <script>
            SELECT s.id AS sku_id, p.id AS spu_id, p.name AS spu_name, p.status AS spu_status,
                   p.category_id, c.name AS category_name, s.properties AS properties_json, s.bar_code, s.stock
            FROM product_sku s
            JOIN product_spu p ON s.spu_id = p.id AND s.tenant_id = p.tenant_id AND p.deleted = 0
            LEFT JOIN product_category c ON c.id = p.category_id AND c.tenant_id = p.tenant_id AND c.deleted = 0
            WHERE s.tenant_id = #{tenantId} AND s.deleted = 0 AND p.status = #{query.spuStatus}
              AND s.stock BETWEEN 0 AND #{query.threshold}
            <if test="query.skuId != null">AND s.id = #{query.skuId}</if>
            <if test="query.barCode != null">AND s.bar_code = #{query.barCode}</if>
            <if test="query.spuName != null">AND LOCATE(#{query.spuName}, p.name) &gt; 0</if>
            <if test="categoryIds.size() > 0">
              AND p.category_id IN
              <foreach collection="categoryIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </if>
            ORDER BY s.stock, s.id
            </script>
            """)
    @Results(@Result(column = "properties_json", property = "propertiesJson", javaType = String.class))
    Page<LowStockRow> selectLowStock(Page<LowStockRow> page, @Param("tenantId") long tenantId, @Param("query") LowStockQuery query,
                                   @Param("categoryIds") Set<Long> categoryIds);
}
