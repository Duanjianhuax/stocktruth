package com.stocktruth.erp.inventory;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.List;

@Mapper
public interface InventoryMapper extends BaseMapper<Inventory> {

    /** 仅更新数量/成本/version，带乐观锁 version 条件；用于盘点回写等受控变更。 */
    @Update("UPDATE inventory SET qty_on_hand=#{qtyOnHand}, version=version+1 " +
            "WHERE id=#{id} AND version=#{version}")
    int updateQtyOnHand(@Param("id") Long id,
                        @Param("qtyOnHand") java.math.BigDecimal qtyOnHand,
                        @Param("version") Integer version);

    /** 同时更新数量与单位成本，带乐观锁 version 条件；P2 收货/质检过账用。 */
    @Update("UPDATE inventory SET qty_on_hand=#{qtyOnHand}, unit_cost=#{unitCost}, version=version+1 " +
            "WHERE id=#{id} AND version=#{version}")
    int updateQtyAndCost(@Param("id") Long id,
                         @Param("qtyOnHand") java.math.BigDecimal qtyOnHand,
                         @Param("unitCost") java.math.BigDecimal unitCost,
                         @Param("version") Integer version);

    /** 可用量聚合（按 SKU）：一次 GROUP BY，替换原内存 O(n²)。 */
    @Select("SELECT sku_id AS skuId, COALESCE(SUM(qty_on_hand - qty_locked),0) AS availableQty " +
            "  FROM inventory WHERE status='AVAILABLE' " +
            "   AND (#{skuId} IS NULL OR sku_id = #{skuId}) " +
            " GROUP BY sku_id ORDER BY sku_id")
    List<SkuAvail> sumAvailableBySku(@Param("skuId") Long skuId);

    /** 可用量聚合（按 SKU+批次）：一次 GROUP BY。 */
    @Select("SELECT sku_id AS skuId, batch_id AS batchId, " +
            "       COALESCE(SUM(qty_on_hand - qty_locked),0) AS availableQty " +
            "  FROM inventory WHERE status='AVAILABLE' " +
            "   AND (#{skuId} IS NULL OR sku_id = #{skuId}) " +
            " GROUP BY sku_id, batch_id ORDER BY sku_id, batch_id")
    List<SkuBatchAvail> sumAvailableBySkuBatch(@Param("skuId") Long skuId);
}
