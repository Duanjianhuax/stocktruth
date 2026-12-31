package com.stocktruth.erp.purchase;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.inventory.Inventory;
import com.stocktruth.erp.inventory.InventoryMapper;
import com.stocktruth.erp.masterdata.Batch;
import com.stocktruth.erp.masterdata.BatchMapper;
import com.stocktruth.erp.masterdata.MasterDataService;
import com.stocktruth.erp.masterdata.Sku;
import com.stocktruth.erp.masterdata.SkuMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 采购相关报表：在途量、待检区。在途是计算值，不落 inventory。 */
@RestController
@RequestMapping("/erp/reports")
@RequiredArgsConstructor
public class PurchaseReportController {

    private static final BigDecimal ZERO = new BigDecimal("0");

    private final PurchaseOrderMapper poMapper;
    private final PurchaseOrderLineMapper poLineMapper;
    private final InventoryMapper inventoryMapper;
    private final MasterDataService masterData;
    private final SkuMapper skuMapper;
    private final BatchMapper batchMapper;

    /** 在途量：按 SKU 汇总，仅限 CONFIRMED / PARTIAL_RECEIVED 订单的 (qty − received_qty)。 */
    @GetMapping("/in-transit")
    public Map<String, Object> inTransit(@RequestParam(required = false) Long skuId) {
        List<PurchaseOrder> orders = poMapper.selectList(new QueryWrapper<PurchaseOrder>()
                .in("status", "CONFIRMED", "PARTIAL_RECEIVED"));
        Map<Long, BigDecimal> bySku = new LinkedHashMap<>();
        List<Map<String, Object>> byOrder = new ArrayList<>();
        for (PurchaseOrder po : orders) {
            List<PurchaseOrderLine> lines = poLineMapper.selectList(
                    new QueryWrapper<PurchaseOrderLine>().eq("order_id", po.getId()));
            BigDecimal orderSum = ZERO;
            for (PurchaseOrderLine l : lines) {
                BigDecimal rem = l.getQty().subtract(l.getReceivedQty());
                if (rem.compareTo(ZERO) > 0) orderSum = orderSum.add(rem);
                if (skuId == null || skuId.equals(l.getSkuId())) {
                    bySku.merge(l.getSkuId(), rem, BigDecimal::add);
                }
            }
            if (orderSum.compareTo(ZERO) > 0) {
                Map<String, Object> om = new LinkedHashMap<>();
                om.put("orderNo", po.getNo());
                om.put("inTransitQty", orderSum);
                byOrder.add(om);
            }
        }
        List<Map<String, Object>> skuOut = new ArrayList<>();
        for (Map.Entry<Long, BigDecimal> e : bySku.entrySet()) {
            if (e.getValue().compareTo(ZERO) == 0) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("skuId", e.getKey());
            Sku s = skuMapper.selectById(e.getKey());
            m.put("skuName", s != null ? s.getName() : null);
            m.put("inTransitQty", e.getValue());
            skuOut.add(m);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("bySku", skuOut);
        root.put("byOrder", byOrder);
        return root;
    }

    /** 待检区：status=PENDING_QC 的台账行，含效期与剩余天数（过期行 remainingDays<0）。 */
    @GetMapping("/pending-qc")
    public List<Map<String, Object>> pendingQc(@RequestParam(required = false) Long skuId,
                                               @RequestParam(required = false) Long warehouseId) {
        QueryWrapper<Inventory> q = new QueryWrapper<Inventory>().eq("status", "PENDING_QC");
        if (skuId != null) q.eq("sku_id", skuId);
        if (warehouseId != null) q.eq("warehouse_id", warehouseId);
        List<Inventory> rows = inventoryMapper.selectList(q);
        LocalDate today = LocalDate.now();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Inventory inv : rows) {
            Batch batch = batchMapper.selectById(inv.getBatchId());
            long remaining = batch != null ? ChronoUnit.DAYS.between(today, batch.getExpiryDate()) : 0;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("inventoryId", inv.getId());
            m.put("skuId", inv.getSkuId());
            m.put("warehouseId", inv.getWarehouseId());
            m.put("batchId", inv.getBatchId());
            m.put("batchNo", batch != null ? batch.getBatchNo() : null);
            m.put("expiryDate", batch != null ? batch.getExpiryDate() : null);
            m.put("remainingDays", remaining);
            m.put("expired", remaining < 0);
            m.put("qtyOnHand", inv.getQtyOnHand());
            m.put("unitCost", inv.getUnitCost());
            out.add(m);
        }
        return out;
    }
}
