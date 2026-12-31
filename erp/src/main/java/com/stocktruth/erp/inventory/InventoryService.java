package com.stocktruth.erp.inventory;

import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.common.DocNoGenerator;
import com.stocktruth.erp.common.InventoryStatus;
import com.stocktruth.erp.masterdata.Batch;
import com.stocktruth.erp.masterdata.MasterDataService;
import com.stocktruth.erp.masterdata.Sku;
import com.stocktruth.erp.masterdata.SkuMapper;
import com.stocktruth.erp.masterdata.Warehouse;
import com.stocktruth.erp.masterdata.WarehouseMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class InventoryService {

    private static final BigDecimal ZERO = new BigDecimal("0");

    private final InventoryMapper inventoryMapper;
    private final InventoryLedgerMapper ledgerMapper;
    private final DocNoGenerator docNo;
    private final MasterDataService masterData;
    private final SkuMapper skuMapper;
    private final WarehouseMapper warehouseMapper;

    // ---- 期初建账 ----
    @Transactional
    public OpeningResult opening(String operator, List<OpeningLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new BizException("INVALID_REQUEST", 400, "期初明细为空");
        }
        Set<String> seen = new HashSet<>();
        for (OpeningLine l : lines) {
            String k = l.skuId() + "|" + l.warehouseId() + "|" + l.batchId() + "|" + l.status();
            if (!seen.add(k)) {
                throw new BizException("DUPLICATE_LINE_IN_REQUEST", 400,
                        "请求内重复行: skuId=" + l.skuId() + " batchId=" + l.batchId()
                                + " warehouseId=" + l.warehouseId() + " status=" + l.status());
            }
        }
        for (OpeningLine l : lines) {
            if (l.status() == null || !(l.status().equals("AVAILABLE") || l.status().equals("PENDING_QC"))) {
                throw new BizException("INVALID_STATUS", 400,
                        "期初仅允许 AVAILABLE / PENDING_QC，实际: " + l.status());
            }
            if (l.qty() == null || l.qty().compareTo(ZERO) < 0) {
                throw new BizException("QTY_NEGATIVE", 400, "期初数量不能为负");
            }
        }
        LocalDate today = LocalDate.now();
        for (OpeningLine l : lines) {
            Sku sku = masterData.requireSku(l.skuId());
            masterData.requireWarehouse(l.warehouseId());
            Batch batch = masterData.requireBatchOfSku(l.batchId(), sku.getId());
            if (l.status().equals("AVAILABLE") && batch.getExpiryDate().isBefore(today)) {
                throw new BizException("EXPIRED_BATCH_NOT_ALLOWED", 400,
                        "过期批次不能建为 AVAILABLE，只可 PENDING_QC: batchId=" + l.batchId());
            }
        }

        // 开账语义：目标台账行已存在 → 409，绝不累加
        for (OpeningLine l : lines) {
            Long cnt = inventoryMapper.selectCount(new QueryWrapper<Inventory>()
                    .eq("sku_id", l.skuId()).eq("warehouse_id", l.warehouseId())
                    .eq("batch_id", l.batchId()).eq("status", l.status()));
            if (cnt != null && cnt > 0) {
                throw new BizException("INVENTORY_ALREADY_EXISTS", 409,
                        "台账行已存在，期初不可在已有余额上累加: skuId=" + l.skuId()
                                + " warehouseId=" + l.warehouseId() + " batchId=" + l.batchId()
                                + " status=" + l.status());
            }
        }

        String bizNo = docNo.next("OP");
        LocalDateTime now = LocalDateTime.now();
        List<OpeningLineResult> lineResults = new ArrayList<>();
        for (OpeningLine l : lines) {
            BigDecimal cost = l.unitCost() == null ? ZERO : l.unitCost();
            Inventory inv = new Inventory();
            inv.setSkuId(l.skuId());
            inv.setWarehouseId(l.warehouseId());
            inv.setBatchId(l.batchId());
            inv.setStatus(l.status());
            inv.setQtyOnHand(l.qty());
            inv.setQtyLocked(ZERO);
            inv.setUnitCost(cost);
            inventoryMapper.insert(inv);

            InventoryLedger led = new InventoryLedger();
            led.setInventoryId(inv.getId());
            led.setSkuId(inv.getSkuId());
            led.setWarehouseId(inv.getWarehouseId());
            led.setBatchId(inv.getBatchId());
            led.setStatus(inv.getStatus());
            led.setBizType("OPENING");
            led.setBizNo(bizNo);
            led.setQtyDelta(l.qty());
            led.setCostDelta(cost);
            led.setQtyAfter(l.qty());
            led.setOperator(operator);
            led.setOccurredAt(now);
            ledgerMapper.insert(led);

            lineResults.add(new OpeningLineResult(inv.getId(), led.getId(), inv.getStatus(), inv.getQtyOnHand()));
        }
        OpeningResult result = new OpeningResult(bizNo, lineResults);
        return result;
    }

    // ---- 查询 ----
    public List<InventoryRow> query(Long skuId, Long warehouseId, String status) {
        QueryWrapper<Inventory> q = new QueryWrapper<>();
        if (skuId != null) q.eq("sku_id", skuId);
        if (warehouseId != null) q.eq("warehouse_id", warehouseId);
        if (status != null && !status.isBlank()) q.eq("status", status);
        q.orderByAsc("sku_id").orderByAsc("warehouse_id").orderByAsc("batch_id");
        List<Inventory> invs = inventoryMapper.selectList(q);
        return enrich(invs);
    }

    private List<InventoryRow> enrich(List<Inventory> invs) {
        Map<Long, Sku> skus = new HashMap<>();
        Map<Long, Warehouse> whs = new HashMap<>();
        Map<Long, Batch> batches = new HashMap<>();
        List<InventoryRow> rows = new ArrayList<>();
        for (Inventory inv : invs) {
            Sku s = skus.computeIfAbsent(inv.getSkuId(), skuMapper::selectById);
            Warehouse w = whs.computeIfAbsent(inv.getWarehouseId(), warehouseMapper::selectById);
            Batch b = batches.computeIfAbsent(inv.getBatchId(), masterData::requireBatchNullable);
            InventoryRow r = new InventoryRow();
            r.setId(inv.getId());
            r.setSkuId(inv.getSkuId());
            r.setSkuCode(s != null ? s.getCode() : null);
            r.setSkuName(s != null ? s.getName() : null);
            r.setWarehouseId(inv.getWarehouseId());
            r.setWarehouseName(w != null ? w.getName() : null);
            r.setBatchId(inv.getBatchId());
            r.setBatchNo(b != null ? b.getBatchNo() : null);
            r.setExpiryDate(b != null ? b.getExpiryDate() : null);
            r.setStatus(inv.getStatus());
            r.setQtyOnHand(inv.getQtyOnHand());
            r.setQtyLocked(inv.getQtyLocked());
            r.setUnitCost(inv.getUnitCost());
            r.setAvailableQty(availableOf(inv));
            rows.add(r);
        }
        return rows;
    }

    /** 可用量唯一口径：仅 AVAILABLE 状态 = qty_on_hand - qty_locked，其余为 0。 */
    public static BigDecimal availableOf(Inventory inv) {
        if (!"AVAILABLE".equals(inv.getStatus())) return ZERO;
        return inv.getQtyOnHand().subtract(inv.getQtyLocked());
    }

    public Inventory requireInventory(Long inventoryId) {
        Inventory inv = inventoryMapper.selectById(inventoryId);
        if (inv == null) throw new BizException("INVALID_REQUEST", 400, "台账行不存在: " + inventoryId);
        return inv;
    }

    public List<InventoryLedger> ledger(Long inventoryId, String from, String to) {
        QueryWrapper<InventoryLedger> q = new QueryWrapper<InventoryLedger>()
                .eq("inventory_id", inventoryId);
        if (from != null && !from.isBlank()) q.ge("occurred_at", from);
        if (to != null && !to.isBlank()) q.le("occurred_at", to);
        q.orderByAsc("occurred_at").orderByAsc("id");
        return ledgerMapper.selectList(q);
    }

    public List<InventoryLedger> ledgerTrace(String bizNo) {
        return ledgerMapper.selectList(new QueryWrapper<InventoryLedger>()
                .eq("biz_no", bizNo).orderByAsc("id"));
    }

    /** 跨仓可用量汇总（不限制仓）。一次 SQL GROUP BY 聚合，避免内存 O(n²) 嵌套。 */
    public List<Map<String, Object>> availableReport(Long skuId) {
        List<SkuAvail> bySkuRows = inventoryMapper.sumAvailableBySku(skuId);
        List<SkuBatchAvail> byBatchRows = inventoryMapper.sumAvailableBySkuBatch(skuId);
        Map<Long, List<Map<String, Object>>> batchBySku = new HashMap<>();
        for (SkuBatchAvail be : byBatchRows) {
            Map<String, Object> bl = new HashMap<>();
            bl.put("skuId", be.getSkuId());
            bl.put("batchId", be.getBatchId());
            bl.put("availableQty", be.getAvailableQty());
            batchBySku.computeIfAbsent(be.getSkuId(), k -> new ArrayList<>()).add(bl);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (SkuAvail e : bySkuRows) {
            Map<String, Object> m = new HashMap<>();
            m.put("skuId", e.getSkuId());
            m.put("availableQty", e.getAvailableQty());
            m.put("byBatch", batchBySku.getOrDefault(e.getSkuId(), new ArrayList<>()));
            out.add(m);
        }
        return out;
    }

    // ---- 供盘点模块复用 ----

    /** 写一条流水（不移动 qty_on_hand，调用方负责先在 inventory 上更新 qty_on_hand），返回流水。 */
    public InventoryLedger writeLedger(Inventory inv, BigDecimal delta, BigDecimal qtyAfter,
                                       String bizType, String bizNo, String operator, String remark,
                                       LocalDateTime now) {
        return writeLedger(inv, delta, ZERO, qtyAfter, bizType, bizNo, operator, remark, now);
    }

    /** 写一条流水（含 lock_delta）；不移动 qty_on_hand，调用方负责先在 inventory 上更新。 */
    public InventoryLedger writeLedger(Inventory inv, BigDecimal delta, BigDecimal lockDelta, BigDecimal qtyAfter,
                                       String bizType, String bizNo, String operator, String remark,
                                       LocalDateTime now) {
        InventoryLedger led = new InventoryLedger();
        led.setInventoryId(inv.getId());
        led.setSkuId(inv.getSkuId());
        led.setWarehouseId(inv.getWarehouseId());
        led.setBatchId(inv.getBatchId());
        led.setStatus(inv.getStatus());
        led.setBizType(bizType);
        led.setBizNo(bizNo);
        led.setQtyDelta(delta);
        led.setLockDelta(lockDelta == null ? ZERO : lockDelta);
        led.setCostDelta(ZERO);
        led.setQtyAfter(qtyAfter);
        led.setOperator(operator);
        led.setRemark(remark);
        led.setOccurredAt(now);
        ledgerMapper.insert(led);
        return led;
    }

    public InventoryMapper inventoryMapper() { return inventoryMapper; }
    public MasterDataService masterData() { return masterData; }

    /** 锁定加/减的唯一入口，供预占引擎复用；返回 false 表示未改变（量不足/版本冲突）。 */
    public boolean tryLock(Long inventoryId, BigDecimal delta, Integer version) {
        return inventoryMapper.lockQty(inventoryId, delta, version) == 1;
    }

    public boolean tryUnlock(Long inventoryId, BigDecimal delta, Integer version) {
        return inventoryMapper.unlockQty(inventoryId, delta, version) == 1;
    }

    public List<FefoCandidate> fefoCandidates(Long skuId, Long warehouseId, LocalDate today) {
        return inventoryMapper.fefoCandidates(skuId, warehouseId, today);
    }

    /** 过期仍在 AVAILABLE 的可用量；正常为 0，非 0 即账实差异（批次主数据被改/历史脏数据）。 */
    public BigDecimal expiredAvailableQty(Long skuId) {
        BigDecimal v = inventoryMapper.expiredAvailableQty(skuId, LocalDate.now());
        return v == null ? ZERO : v;
    }

    // ---- P2 采购/收货复用的台账原语 ----

    /** 取台账行；不存在则建一行 qty=0（status 任意）。并发建同键由 uk_inv 兜底，冲突后回读。 */
    public Inventory getOrCreateRow(Long skuId, Long warehouseId, Long batchId, String status) {
        Inventory inv = inventoryMapper.selectOne(new QueryWrapper<Inventory>()
                .eq("sku_id", skuId).eq("warehouse_id", warehouseId)
                .eq("batch_id", batchId).eq("status", status));
        if (inv != null) return inv;
        Inventory fresh = new Inventory();
        fresh.setSkuId(skuId);
        fresh.setWarehouseId(warehouseId);
        fresh.setBatchId(batchId);
        fresh.setStatus(status);
        fresh.setQtyOnHand(ZERO);
        fresh.setQtyLocked(ZERO);
        fresh.setUnitCost(ZERO);
        fresh.setVersion(0);
        try {
            inventoryMapper.insert(fresh);
            return fresh;
        } catch (org.springframework.dao.DuplicateKeyException dup) {
            return inventoryMapper.selectOne(new QueryWrapper<Inventory>()
                    .eq("sku_id", skuId).eq("warehouse_id", warehouseId)
                    .eq("batch_id", batchId).eq("status", status));
        }
    }

    /** 受控改行数量/成本并落一条流水；qty_locked 不动。调用方给定 qtyAfter 与 costDelta。 */
    public InventoryLedger postMove(Inventory inv, BigDecimal newQty, BigDecimal newUnitCost,
                                    BigDecimal qtyDelta, BigDecimal qtyAfter, BigDecimal costDelta,
                                    String bizType, String bizNo, String operator, String remark,
                                    LocalDateTime now) {
        int upd = inventoryMapper.updateQtyAndCost(inv.getId(), newQty, newUnitCost, inv.getVersion());
        if (upd != 1) {
            throw new BizException("INVALID_REQUEST", 409, "台账并发冲突，请重试");
        }
        InventoryLedger led = new InventoryLedger();
        led.setInventoryId(inv.getId());
        led.setSkuId(inv.getSkuId());
        led.setWarehouseId(inv.getWarehouseId());
        led.setBatchId(inv.getBatchId());
        led.setStatus(inv.getStatus());
        led.setBizType(bizType);
        led.setBizNo(bizNo);
        led.setQtyDelta(qtyDelta);
        led.setCostDelta(costDelta);
        led.setQtyAfter(qtyAfter);
        led.setOperator(operator);
        led.setRemark(remark);
        led.setOccurredAt(now);
        ledgerMapper.insert(led);
        return led;
    }
}
