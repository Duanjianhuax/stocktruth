package com.stocktruth.erp.purchase;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.common.DocNoGenerator;
import com.stocktruth.erp.inventory.Inventory;
import com.stocktruth.erp.inventory.InventoryLedger;
import com.stocktruth.erp.inventory.InventoryService;
import com.stocktruth.erp.masterdata.Batch;
import com.stocktruth.erp.masterdata.MasterDataService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 收货入库 + 质检判定。单号 RK。
 *
 * 收货只产生 PENDING_QC 行（RECEIPT 流水），不进可用量；
 * 转 AVAILABLE / DEFECTIVE 必须经质检，且每次合格的 passQty、不合格的 failQty
 * 各自生成 QC_PASS_OUT/IN、QC_FAIL_OUT/IN 两条流水。
 */
@Service
@RequiredArgsConstructor
public class ReceiptService {

    private static final BigDecimal ZERO = new BigDecimal("0");

    private final ReceiptMapper receiptMapper;
    private final ReceiptLineMapper receiptLineMapper;
    private final PurchaseOrderMapper poMapper;
    private final PurchaseOrderLineMapper poLineMapper;
    private final PurchaseService purchaseService;
    private final AsnService asnService;
    private final InventoryService inventoryService;
    private final MasterDataService masterData;
    private final DocNoGenerator docNo;

    // ================= 收货入库 =================

    @Transactional
    public Map<String, Object> createReceipt(ReceiptCmd cmd, String operator) {
        PurchaseOrder po = purchaseService.requirePo(cmd.orderNo());
        if (!"CONFIRMED".equals(po.getStatus()) && !"PARTIAL_RECEIVED".equals(po.getStatus())) {
            throw new BizException("PO_STATUS_INVALID", 409,
                    "只有 CONFIRMED / PARTIAL_RECEIVED 的订单可收货，当前: " + po.getStatus());
        }
        masterData.requireWarehouse(cmd.warehouseId());
        if (cmd.lines() == null || cmd.lines().isEmpty()) {
            throw new BizException("INVALID_REQUEST", 400, "收货明细为空");
        }

        // 订单行索引
        Map<Long, PurchaseOrderLine> orderLines = new HashMap<>();
        for (PurchaseOrderLine l : purchaseService.linesOf(po.getId())) orderLines.put(l.getId(), l);

        // ASN：若给定，必须完整覆盖其全部行且逐行数量一致
        Asn asn = null;
        if (cmd.asnNo() != null && !cmd.asnNo().isBlank()) {
            asn = asnService.requireAsn(cmd.asnNo());
            if (!asn.getOrderId().equals(po.getId())) {
                throw new BizException("ASN_QTY_MISMATCH", 400, "到货通知不属于该订单: " + cmd.asnNo());
            }
            if (!"CREATED".equals(asn.getStatus())) {
                throw new BizException("ASN_QTY_MISMATCH", 400, "到货通知状态不可收: " + asn.getStatus());
            }
            Map<Long, BigDecimal> asnQty = new HashMap<>();
            for (AsnLine al : asnService.linesOf(asn.getId())) asnQty.merge(al.getOrderLineId(), al.getQty(), BigDecimal::add);
            Map<Long, BigDecimal> recvQty = new HashMap<>();
            for (ReceiptLineCmd rl : cmd.lines()) recvQty.merge(rl.orderLineId(), rl.qty(), BigDecimal::add);
            if (!asnQty.keySet().equals(recvQty.keySet())) {
                throw new BizException("ASN_QTY_MISMATCH", 400, "收货未覆盖到货通知全部行");
            }
            for (Map.Entry<Long, BigDecimal> e : asnQty.entrySet()) {
                if (recvQty.get(e.getKey()).compareTo(e.getValue()) != 0) {
                    throw new BizException("ASN_QTY_MISMATCH", 400,
                            "到货明细数量与通知不一致: orderLineId=" + e.getKey());
                }
            }
        }

        // 全量校验：行归属、数量、超收（整单不落）
        Set<Long> seen = new HashSet<>();
        for (ReceiptLineCmd rl : cmd.lines()) {
            PurchaseOrderLine ol = orderLines.get(rl.orderLineId());
            if (ol == null) throw new BizException("LINE_NOT_IN_ORDER", 400, "明细不属于该订单: " + rl.orderLineId());
            if (!seen.add(rl.orderLineId())) {
                throw new BizException("DUPLICATE_LINE_IN_REQUEST", 400, "同一订单行重复收货: " + rl.orderLineId());
            }
            if (rl.qty() == null || rl.qty().compareTo(ZERO) <= 0) {
                throw new BizException("QTY_NEGATIVE", 400, "收货数量必须为正");
            }
            if (rl.batch() == null || rl.batch().batchNo() == null || rl.batch().batchNo().isBlank()
                    || rl.batch().productionDate() == null || rl.batch().expiryDate() == null) {
                throw new BizException("INVALID_REQUEST", 400, "批次信息不完整");
            }
            if (ol.getReceivedQty().add(rl.qty()).compareTo(ol.getQty()) > 0) {
                throw new BizException("QTY_EXCEED_ORDERED", 400,
                        "超收: orderLineId=" + rl.orderLineId() + " 订购=" + ol.getQty()
                                + " 已收=" + ol.getReceivedQty() + " 本次=" + rl.qty());
            }
        }

        String no = docNo.next("RK");
        LocalDateTime now = LocalDateTime.now();
        Receipt receipt = new Receipt();
        receipt.setNo(no);
        receipt.setOrderId(po.getId());
        receipt.setAsnId(asn != null ? asn.getId() : null);
        receipt.setWarehouseId(cmd.warehouseId());
        receipt.setStatus("PENDING_QC");
        receipt.setReceivedBy(operator);
        receipt.setCreatedAt(now);
        receipt.setVersion(0);
        receiptMapper.insert(receipt);

        for (ReceiptLineCmd rl : cmd.lines()) {
            PurchaseOrderLine ol = orderLines.get(rl.orderLineId());
            Batch batch = masterData.findOrCreateBatch(ol.getSkuId(),
                    rl.batch().batchNo(), rl.batch().productionDate(), rl.batch().expiryDate());
            BigDecimal price = rl.unitPrice() != null ? rl.unitPrice() : ol.getUnitPrice();

            ReceiptLine rle = new ReceiptLine();
            rle.setReceiptId(receipt.getId());
            rle.setOrderLineId(ol.getId());
            rle.setSkuId(ol.getSkuId());
            rle.setBatchId(batch.getId());
            rle.setQty(rl.qty());
            rle.setPassQty(ZERO);
            rle.setFailQty(ZERO);
            rle.setUnitPrice(price);
            receiptLineMapper.insert(rle);

            // 过账：PENDING_QC 行 +qty，cost_delta=0，unit_cost=price
            Inventory pend = inventoryService.getOrCreateRow(ol.getSkuId(), cmd.warehouseId(), batch.getId(), "PENDING_QC");
            BigDecimal newQty = pend.getQtyOnHand().add(rl.qty());
            inventoryService.postMove(pend, newQty, price, rl.qty(), newQty, ZERO,
                    "RECEIPT", no, operator, null, now);

            // 订单行累计已收
            ol.setReceivedQty(ol.getReceivedQty().add(rl.qty()));
            poLineMapper.updateById(ol);
        }

        // 推进订单状态
        boolean allReceived = true;
        for (PurchaseOrderLine ol : purchaseService.linesOf(po.getId())) {
            if (ol.getReceivedQty().compareTo(ol.getQty()) < 0) { allReceived = false; break; }
        }
        poMapper.setStatus(po.getId(), allReceived ? "RECEIVED" : "PARTIAL_RECEIVED");

        if (asn != null) asnService.markReceived(asn.getId());

        return receiptDetail(no);
    }

    // ================= 质检判定 =================

    @Transactional
    public Map<String, Object> qc(String no, List<QcLineCmd> lines, String operator) {
        Receipt receipt = requireReceipt(no);
        if (!"PENDING_QC".equals(receipt.getStatus())) {
            throw new BizException("RECEIPT_ALREADY_QC", 409, "入库单已质检: " + no);
        }
        List<ReceiptLine> dbLines = receiptLineMapper.selectList(
                new QueryWrapper<ReceiptLine>().eq("receipt_id", receipt.getId()).orderByAsc("id"));
        Map<Long, ReceiptLine> byId = new HashMap<>();
        for (ReceiptLine l : dbLines) byId.put(l.getId(), l);
        if (lines == null || lines.size() != dbLines.size()) {
            throw new BizException("QC_QTY_MISMATCH", 400, "质检明细必须覆盖全部收货行");
        }

        // 全量校验（整单不落）
        Set<Long> seen = new HashSet<>();
        for (QcLineCmd q : lines) {
            ReceiptLine rl = byId.get(q.lineId());
            if (rl == null) throw new BizException("QC_QTY_MISMATCH", 400, "质检行不属于该入库单: " + q.lineId());
            if (!seen.add(q.lineId())) throw new BizException("QC_QTY_MISMATCH", 400, "质检行重复: " + q.lineId());
            BigDecimal pass = nz(q.passQty()), fail = nz(q.failQty());
            if (pass.compareTo(ZERO) < 0 || fail.compareTo(ZERO) < 0) {
                throw new BizException("QC_QTY_MISMATCH", 400, "合格/不合格数量不能为负");
            }
            if (pass.add(fail).compareTo(rl.getQty()) != 0) {
                throw new BizException("QC_QTY_MISMATCH", 400,
                        "合格+不合格必须等于收货数: line=" + q.lineId() + " 收=" + rl.getQty());
            }
        }

        // 过期闸门：任何 passQty>0 且批次过期 → 整单拒绝，待检与订单已收数不变
        LocalDate today = LocalDate.now();
        for (QcLineCmd q : lines) {
            if (nz(q.passQty()).compareTo(ZERO) > 0) {
                Batch batch = masterData.requireBatch(byId.get(q.lineId()).getBatchId());
                if (batch.getExpiryDate().isBefore(today)) {
                    throw new BizException("EXPIRED_BATCH_NOT_ALLOWED", 400,
                            "过期批次不能判合格: batchNo=" + batch.getBatchNo());
                }
            }
        }

        // CAS 抢判定权
        int cas = receiptMapper.qcCas(no, receipt.getVersion(), LocalDateTime.now());
        if (cas != 1) {
            throw new BizException("RECEIPT_ALREADY_QC", 409, "入库单已被判定: " + no);
        }

        LocalDateTime now = LocalDateTime.now();
        for (QcLineCmd q : lines) {
            ReceiptLine rl = byId.get(q.lineId());
            BigDecimal pass = nz(q.passQty());
            BigDecimal fail = nz(q.failQty());

            if (pass.compareTo(ZERO) > 0) {
                movePendingOut(receipt, rl, pass, "QC_PASS_OUT", no, operator, now);
                moveAvailableIn(receipt, rl, pass, "QC_PASS_IN", no, operator, now);
            }
            if (fail.compareTo(ZERO) > 0) {
                movePendingOut(receipt, rl, fail, "QC_FAIL_OUT", no, operator, now);
                moveDefectiveIn(receipt, rl, fail, "QC_FAIL_IN", no, operator, now);
            }
            rl.setPassQty(pass);
            rl.setFailQty(fail);
            receiptLineMapper.updateById(rl);
        }
        return receiptDetail(no);
    }

    private void movePendingOut(Receipt receipt, ReceiptLine rl, BigDecimal qty, String bizType,
                                String no, String operator, LocalDateTime now) {
        Inventory pend = inventoryService.getOrCreateRow(rl.getSkuId(), receipt.getWarehouseId(), rl.getBatchId(), "PENDING_QC");
        BigDecimal newQty = pend.getQtyOnHand().subtract(qty);
        if (newQty.compareTo(ZERO) < 0) {
            throw new BizException("QC_QTY_MISMATCH", 400, "待检数量不足，无法转移");
        }
        BigDecimal costDelta = qty.multiply(pend.getUnitCost()).negate();
        inventoryService.postMove(pend, newQty, pend.getUnitCost(), qty.negate(), newQty, costDelta,
                bizType, no, operator, null, now);
    }

    private void moveAvailableIn(Receipt receipt, ReceiptLine rl, BigDecimal qty, String bizType,
                                 String no, String operator, LocalDateTime now) {
        Inventory avail = inventoryService.getOrCreateRow(rl.getSkuId(), receipt.getWarehouseId(), rl.getBatchId(), "AVAILABLE");
        BigDecimal oldQty = avail.getQtyOnHand();
        BigDecimal oldCost = avail.getUnitCost();
        BigDecimal price = rl.getUnitPrice();
        BigDecimal newQty = oldQty.add(qty);
        BigDecimal newCost;
        if (newQty.compareTo(ZERO) == 0) {
            newCost = price;
        } else {
            newCost = oldQty.multiply(oldCost).add(qty.multiply(price))
                    .divide(newQty, 6, RoundingMode.HALF_UP);
        }
        BigDecimal oldAmount = oldQty.multiply(oldCost);
        BigDecimal newAmount = newQty.multiply(newCost);
        BigDecimal costDelta = newAmount.subtract(oldAmount);
        inventoryService.postMove(avail, newQty, newCost, qty, newQty, costDelta,
                bizType, no, operator, null, now);
    }

    private void moveDefectiveIn(Receipt receipt, ReceiptLine rl, BigDecimal qty, String bizType,
                                 String no, String operator, LocalDateTime now) {
        Inventory defect = inventoryService.getOrCreateRow(rl.getSkuId(), receipt.getWarehouseId(), rl.getBatchId(), "DEFECTIVE");
        BigDecimal price = rl.getUnitPrice();
        BigDecimal newQty = defect.getQtyOnHand().add(qty);
        BigDecimal costDelta = qty.multiply(price);
        inventoryService.postMove(defect, newQty, price, qty, newQty, costDelta,
                bizType, no, operator, null, now);
    }

    // ================= 查询 =================

    public Receipt requireReceipt(String no) {
        Receipt r = receiptMapper.selectOne(new QueryWrapper<Receipt>().eq("no", no));
        if (r == null) throw new BizException("RECEIPT_NOT_FOUND", 404, "入库单不存在: " + no);
        return r;
    }

    public List<Map<String, Object>> list(String status) {
        QueryWrapper<Receipt> q = new QueryWrapper<>();
        if (status != null && !status.isBlank()) q.eq("status", status);
        q.orderByDesc("id");
        List<Receipt> list = receiptMapper.selectList(q);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Receipt r : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("receipt", r);
            m.put("lines", enrichLines(r.getId()));
            out.add(m);
        }
        return out;
    }

    public Map<String, Object> receiptDetail(String no) {
        Receipt r = requireReceipt(no);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("receipt", r);
        m.put("lines", enrichLines(r.getId()));
        return m;
    }

    private List<Map<String, Object>> enrichLines(Long receiptId) {
        List<ReceiptLine> lines = receiptLineMapper.selectList(
                new QueryWrapper<ReceiptLine>().eq("receipt_id", receiptId).orderByAsc("id"));
        List<Map<String, Object>> out = new ArrayList<>();
        for (ReceiptLine l : lines) {
            Batch batch = masterData.requireBatch(l.getBatchId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", l.getId());
            m.put("orderLineId", l.getOrderLineId());
            m.put("skuId", l.getSkuId());
            m.put("batchId", l.getBatchId());
            m.put("batchNo", batch.getBatchNo());
            m.put("expiryDate", batch.getExpiryDate());
            m.put("qty", l.getQty());
            m.put("passQty", l.getPassQty());
            m.put("failQty", l.getFailQty());
            m.put("unitPrice", l.getUnitPrice());
            out.add(m);
        }
        return out;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? ZERO : v;
    }

    public List<InventoryLedger> ledgerTraceOf(String bizNo) {
        return inventoryService.ledgerTrace(bizNo);
    }

    public record BatchCmd(String batchNo, LocalDate productionDate, LocalDate expiryDate) {}
    public record ReceiptLineCmd(Long orderLineId, BigDecimal qty, BigDecimal unitPrice, BatchCmd batch) {}
    public record ReceiptCmd(String orderNo, String asnNo, Long warehouseId, List<ReceiptLineCmd> lines) {}
    public record QcLineCmd(Long lineId, BigDecimal passQty, BigDecimal failQty, String reasonCode) {}
}
