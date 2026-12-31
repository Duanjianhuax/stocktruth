package com.stocktruth.erp.inventory;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.time.LocalDate;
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

    /**
     * 原子加锁：量不足或版本冲突时返回 0，调用方据此换批/重试。绝不先查再判。
     * 不超卖的唯一保证点就在 WHERE 里的 qty_on_hand - qty_locked >= delta。
     */
    @Update("UPDATE inventory SET qty_locked = qty_locked + #{delta}, version = version + 1 " +
            "WHERE id = #{id} AND status = 'AVAILABLE' AND version = #{version} " +
            "  AND qty_on_hand - qty_locked >= #{delta}")
    int lockQty(@Param("id") Long id, @Param("delta") java.math.BigDecimal delta,
                @Param("version") Integer version);

    /** 原子解锁：锁定量不足时返回 0 → 上层报 LOCK_LEDGER_INCONSISTENT，宁可不改数。 */
    @Update("UPDATE inventory SET qty_locked = qty_locked - #{delta}, version = version + 1 " +
            "WHERE id = #{id} AND version = #{version} AND qty_locked >= #{delta}")
    int unlockQty(@Param("id") Long id, @Param("delta") java.math.BigDecimal delta,
                  @Param("version") Integer version);

    /** FEFO 候选：只读不加锁；效期下限由应用侧传参（不写 CURDATE/NOW，避 H2/MySQL 时区差）。 */
    @Select("SELECT i.id AS inventoryId, i.batch_id AS batchId, b.batch_no AS batchNo, " +
            "       i.qty_on_hand - i.qty_locked AS avail, i.version AS version, b.expiry_date AS expiryDate " +
            "  FROM inventory i JOIN batch b ON b.id = i.batch_id " +
            " WHERE i.sku_id = #{skuId} AND i.warehouse_id = #{warehouseId} AND i.status = 'AVAILABLE' " +
            "   AND i.qty_on_hand - i.qty_locked > 0 " +
            "   AND b.expiry_date >= #{today} " +
            " ORDER BY b.expiry_date ASC, b.id ASC, i.id ASC")
    List<FefoCandidate> fefoCandidates(@Param("skuId") Long skuId,
                                       @Param("warehouseId") Long warehouseId,
                                       @Param("today") LocalDate today);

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

    /** 过期仍挂在 AVAILABLE 的可用量合计（应恒为 0；非 0 即账实差异信号）。 */
    @Select("SELECT COALESCE(SUM(i.qty_on_hand - i.qty_locked),0) " +
            "  FROM inventory i JOIN batch b ON b.id = i.batch_id " +
            " WHERE i.status='AVAILABLE' AND b.expiry_date < #{today} " +
            "   AND (#{skuId} IS NULL OR i.sku_id = #{skuId})")
    BigDecimal expiredAvailableQty(@Param("skuId") Long skuId, @Param("today") LocalDate today);
}
