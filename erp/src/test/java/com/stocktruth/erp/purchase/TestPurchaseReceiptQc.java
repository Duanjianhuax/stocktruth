package com.stocktruth.erp.purchase;

import com.stocktruth.erp.AbstractIntegrationTest;
import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.common.IdempotencyService;
import com.stocktruth.erp.inventory.InventoryService;
import com.stocktruth.erp.masterdata.Sku;
import com.stocktruth.erp.masterdata.Supplier;
import com.stocktruth.erp.masterdata.Warehouse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** P2 采购链路 + 收货 + 质检的核心断言（H2）。 */
class TestPurchaseReceiptQc extends AbstractIntegrationTest {

    @Autowired PurchaseService purchaseService;
    @Autowired AsnService asnService;
    @Autowired ReceiptService receiptService;
    @Autowired InventoryService inv;
    @Autowired IdempotencyService idem;

    private Supplier supplier() {
        return masterData.createSupplier("SUP1", "供应商一", "张三");
    }

    /** 建并确认一张订单，返回 orderNo。 */
    private String confirmedOrder(Sku s, Warehouse w, BigDecimal qty, BigDecimal price) {
        Supplier sup = supplier();
        Map<String, Object> po = purchaseService.createOrder(new PurchaseService.CreateOrderCmd(
                sup.getId(), w.getId(), null, LocalDate.now().plusDays(7),
                List.of(new PurchaseService.OrderLineCmd(s.getId(), qty, price))));
        PurchaseOrder order = (PurchaseOrder) po.get("purchaseOrder");
        purchaseService.confirmOrder(order.getNo());
        return order.getNo();
    }

    private ReceiptService.BatchCmd futureBatchCmd(String no) {
        LocalDate exp = LocalDate.now().plusDays(180);
        return new ReceiptService.BatchCmd(no, exp.minusDays(30), exp);
    }

    @Test
    void receiveToPendingQc_notCountedInAvailable_thenQcTwoLedgersEach() {
        Sku s = sku("S1");
        Warehouse w = wh("W1");
        String orderNo = confirmedOrder(s, w, new BigDecimal("10"), new BigDecimal("3"));

        // 收货 → PENDING_QC
        Map<String, Object> rec = receiptService.createReceipt(new ReceiptService.ReceiptCmd(
                orderNo, null, w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(
                        orderLineId(orderNo, s.getId()), new BigDecimal("10"), new BigDecimal("3"), futureBatchCmd("B1")))),
                "op");
        Receipt receipt = (Receipt) rec.get("receipt");
        assertThat(receipt.getNo()).startsWith("RK");
        assertThat(receipt.getStatus()).isEqualTo("PENDING_QC");

        // 待检行存在，可用量仍为 0
        Integer pend = jdbc.queryForObject("SELECT COUNT(*) FROM inventory WHERE status='PENDING_QC'", Integer.class);
        assertThat(pend).isEqualTo(1);
        Integer avail = jdbc.queryForObject("SELECT COUNT(*) FROM inventory WHERE status='AVAILABLE'", Integer.class);
        assertThat(avail).isEqualTo(0);

        // 质检 pass 6 fail 4
        Long recLineId = lineIdOf(receipt.getNo());
        receiptService.qc(receipt.getNo(),
                List.of(new ReceiptService.QcLineCmd(recLineId, new BigDecimal("6"), new BigDecimal("4"), "DAMAGED")),
                "op");

        // 两条 PASS 流水、两条 FAIL 流水；待检结余 0，可用 6，残次 4
        assertThat(ledgerCount(receipt.getNo(), "QC_PASS_OUT")).isEqualTo(1);
        assertThat(ledgerCount(receipt.getNo(), "QC_PASS_IN")).isEqualTo(1);
        assertThat(ledgerCount(receipt.getNo(), "QC_FAIL_OUT")).isEqualTo(1);
        assertThat(ledgerCount(receipt.getNo(), "QC_FAIL_IN")).isEqualTo(1);

        assertThat(qtyOf("PENDING_QC")).isEqualByComparingTo("0");
        assertThat(qtyOf("AVAILABLE")).isEqualByComparingTo("6");
        assertThat(qtyOf("DEFECTIVE")).isEqualByComparingTo("4");

        // 各 qty_after 自洽：可用行 6，残次行 4
        assertThat(qtyAfter(receipt.getNo(), "QC_PASS_IN")).isEqualByComparingTo("6");
        assertThat(qtyAfter(receipt.getNo(), "QC_FAIL_IN")).isEqualByComparingTo("4");
    }

    @Test
    void expiredBatch_txRejected_afterPass_wholeRolledBack() {
        Sku s = sku("S1");
        Warehouse w = wh("W1");
        String orderNo = confirmedOrder(s, w, new BigDecimal("10"), new BigDecimal("3"));
        LocalDate exp = LocalDate.now().minusDays(1);
        var expiredBatch = new ReceiptService.BatchCmd("EXP", exp.minusDays(30), exp);

        Map<String, Object> rec = receiptService.createReceipt(new ReceiptService.ReceiptCmd(
                orderNo, null, w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(orderLineId(orderNo, s.getId()),
                        new BigDecimal("10"), new BigDecimal("3"), expiredBatch))), "op");
        Receipt receipt = (Receipt) rec.get("receipt");
        Long recLineId = lineIdOf(receipt.getNo());
        BigDecimal recvBefore = jdbc.queryForObject(
                "SELECT received_qty FROM purchase_order_line WHERE order_id=(SELECT id FROM purchase_order WHERE no=?)",
                BigDecimal.class, orderNo);
        BigDecimal pendBefore = qtyOf("PENDING_QC");

        assertThatThrownBy(() -> receiptService.qc(receipt.getNo(),
                List.of(new ReceiptService.QcLineCmd(recLineId, new BigDecimal("5"), new BigDecimal("5"), "OTHER")), "op"))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo("EXPIRED_BATCH_NOT_ALLOWED");

        // 整单不落：待检数量、订单已收数都不变
        assertThat(qtyOf("PENDING_QC")).isEqualByComparingTo(pendBefore);
        BigDecimal recvAfter = jdbc.queryForObject(
                "SELECT received_qty FROM purchase_order_line WHERE order_id=(SELECT id FROM purchase_order WHERE no=?)",
                BigDecimal.class, orderNo);
        assertThat(recvAfter).isEqualByComparingTo(recvBefore);
    }

    @Test
    void overReceive_rejected_noLedgerProduced() {
        Sku s = sku("S1");
        Warehouse w = wh("W1");
        String orderNo = confirmedOrder(s, w, new BigDecimal("10"), new BigDecimal("3"));
        Long lineId = orderLineId(orderNo, s.getId());
        // 先收 6（PARTIAL_RECEIVED），剩余 4
        receiptService.createReceipt(new ReceiptService.ReceiptCmd(orderNo, null, w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(lineId, new BigDecimal("6"), new BigDecimal("3"), futureBatchCmd("B1")))), "op");

        int ledBefore = jdbc.queryForObject("SELECT COUNT(*) FROM inventory_ledger", Integer.class);
        // 再收 5 > 剩余 4 → 超收
        assertThatThrownBy(() -> receiptService.createReceipt(new ReceiptService.ReceiptCmd(orderNo, null, w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(lineId, new BigDecimal("5"), new BigDecimal("3"), futureBatchCmd("B2")))), "op"))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo("QTY_EXCEED_ORDERED");
        int ledAfter = jdbc.queryForObject("SELECT COUNT(*) FROM inventory_ledger", Integer.class);
        assertThat(ledAfter).isEqualTo(ledBefore);
    }

    @Test
    void qcAmountBalanced_withinTolerance() {
        Sku s = sku("S1");
        Warehouse w = wh("W1");
        String orderNo = confirmedOrder(s, w, new BigDecimal("10"), new BigDecimal("3"));
        // 先给可用行一个旧成本，制造移动加权场景
        var b0 = futureBatch(s.getId(), "BX");
        inv.opening("seed", List.of(new com.stocktruth.erp.inventory.OpeningLine(
                s.getId(), w.getId(), b0.getId(), "AVAILABLE", new BigDecimal("10"), new BigDecimal("2"))));

        var batchCmd = new ReceiptService.BatchCmd(b0.getBatchNo(), b0.getProductionDate(), b0.getExpiryDate());
        Map<String, Object> rec = receiptService.createReceipt(new ReceiptService.ReceiptCmd(orderNo, null, w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(orderLineId(orderNo, s.getId()), new BigDecimal("10"), new BigDecimal("4"), batchCmd))), "op");
        Receipt receipt = (Receipt) rec.get("receipt");
        Long recLineId = lineIdOf(receipt.getNo());

        // 金额对平：转移前后 Σ(qty×unit_cost) 差额 = Σ cost_delta（≤ 1e-6 舍入误差）
        BigDecimal amountBefore = qtyOf("AVAILABLE").multiply(unitCostOf("AVAILABLE"))
                .add(qtyOf("PENDING_QC").multiply(unitCostOf("PENDING_QC")));

        receiptService.qc(receipt.getNo(),
                List.of(new ReceiptService.QcLineCmd(recLineId, new BigDecimal("6"), new BigDecimal("4"), "DAMAGED")), "op");

        BigDecimal amountAfter = qtyOf("AVAILABLE").multiply(unitCostOf("AVAILABLE"))
                .add(qtyOf("PENDING_QC").multiply(unitCostOf("PENDING_QC")))
                .add(qtyOf("DEFECTIVE").multiply(unitCostOf("DEFECTIVE")));
        BigDecimal costDeltaSum = jdbc.queryForObject(
                "SELECT COALESCE(SUM(cost_delta),0) FROM inventory_ledger WHERE biz_no=?", BigDecimal.class, receipt.getNo());
        BigDecimal moved = amountAfter.subtract(amountBefore);
        // 两者都能反映金额迁移，差额应极小（舍入）
        assertThat(moved.subtract(costDeltaSum).abs()).isLessThanOrEqualTo(new BigDecimal("0.000001"));
    }

    @Test
    void qcTwiceSecondRejected_receiptAlreadyQc() {
        Sku s = sku("S1");
        Warehouse w = wh("W1");
        String orderNo = confirmedOrder(s, w, new BigDecimal("10"), new BigDecimal("3"));
        Map<String, Object> rec = receiptService.createReceipt(new ReceiptService.ReceiptCmd(orderNo, null, w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(orderLineId(orderNo, s.getId()), new BigDecimal("10"), new BigDecimal("3"), futureBatchCmd("B1")))), "op");
        Receipt receipt = (Receipt) rec.get("receipt");
        Long recLineId = lineIdOf(receipt.getNo());
        receiptService.qc(receipt.getNo(),
                List.of(new ReceiptService.QcLineCmd(recLineId, new BigDecimal("10"), BigDecimal.ZERO, null)), "op");
        assertThatThrownBy(() -> receiptService.qc(receipt.getNo(),
                List.of(new ReceiptService.QcLineCmd(recLineId, new BigDecimal("10"), BigDecimal.ZERO, null)), "op"))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo("RECEIPT_ALREADY_QC");
    }

    @Test
    void qcQtyMismatch_rejected() {
        Sku s = sku("S1");
        Warehouse w = wh("W1");
        String orderNo = confirmedOrder(s, w, new BigDecimal("10"), new BigDecimal("3"));
        Map<String, Object> rec = receiptService.createReceipt(new ReceiptService.ReceiptCmd(orderNo, null, w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(orderLineId(orderNo, s.getId()), new BigDecimal("10"), new BigDecimal("3"), futureBatchCmd("B1")))), "op");
        Receipt receipt = (Receipt) rec.get("receipt");
        Long recLineId = lineIdOf(receipt.getNo());
        assertThatThrownBy(() -> receiptService.qc(receipt.getNo(),
                List.of(new ReceiptService.QcLineCmd(recLineId, new BigDecimal("6"), new BigDecimal("3"), null)), "op"))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo("QC_QTY_MISMATCH");
    }

    @Test
    void partialReceive_thenFull_orderStatusTransitions() {
        Sku s = sku("S1");
        Warehouse w = wh("W1");
        String orderNo = confirmedOrder(s, w, new BigDecimal("10"), new BigDecimal("3"));
        Long lineId = orderLineId(orderNo, s.getId());
        receiptService.createReceipt(new ReceiptService.ReceiptCmd(orderNo, null, w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(lineId, new BigDecimal("4"), new BigDecimal("3"), futureBatchCmd("B1")))), "op");
        assertThat(orderStatus(orderNo)).isEqualTo("PARTIAL_RECEIVED");
        receiptService.createReceipt(new ReceiptService.ReceiptCmd(orderNo, null, w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(lineId, new BigDecimal("6"), new BigDecimal("3"), futureBatchCmd("B2")))), "op");
        assertThat(orderStatus(orderNo)).isEqualTo("RECEIVED");
        BigDecimal inTransit = purchaseService.inTransitOfOrder(
                jdbc.queryForObject("SELECT id FROM purchase_order WHERE no=?", Long.class, orderNo));
        assertThat(inTransit).isEqualByComparingTo("0");
    }

    @Test
    void asnFullCoverageRequired_elseMismatch() {
        Sku s = sku("S1");
        Warehouse w = wh("W1");
        String orderNo = confirmedOrder(s, w, new BigDecimal("10"), new BigDecimal("3"));
        Long lineId = orderLineId(orderNo, s.getId());
        Map<String, Object> asn = asnService.create(orderNo, LocalDate.now().plusDays(2),
                List.of(new AsnService.AsnLineCmd(lineId, new BigDecimal("10"))));
        Asn a = (Asn) asn.get("asn");

        // 少收 → ASN_QTY_MISMATCH
        assertThatThrownBy(() -> receiptService.createReceipt(new ReceiptService.ReceiptCmd(orderNo, a.getNo(), w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(lineId, new BigDecimal("8"), new BigDecimal("3"), futureBatchCmd("B1")))), "op"))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo("ASN_QTY_MISMATCH");

        // 全收 → 成功，ASN RECEIVED
        receiptService.createReceipt(new ReceiptService.ReceiptCmd(orderNo, a.getNo(), w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(lineId, new BigDecimal("10"), new BigDecimal("3"), futureBatchCmd("B1")))), "op");
        String asnStatus = jdbc.queryForObject("SELECT status FROM asn WHERE no=?", String.class, a.getNo());
        assertThat(asnStatus).isEqualTo("RECEIVED");
    }

    @Test
    void idempotentReceipt_sameKeyNoDuplicate() {
        Sku s = sku("S1");
        Warehouse w = wh("W1");
        String orderNo = confirmedOrder(s, w, new BigDecimal("10"), new BigDecimal("3"));
        ReceiptService.ReceiptCmd cmd = new ReceiptService.ReceiptCmd(orderNo, null, w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(orderLineId(orderNo, s.getId()),
                        new BigDecimal("10"), new BigDecimal("3"), futureBatchCmd("B1"))));

        var r1 = idem.execute("RECEIPT", "rk-key", cmd, () -> receiptService.createReceipt(cmd, "op"));
        var r2 = idem.execute("RECEIPT", "rk-key", cmd, () -> receiptService.createReceipt(cmd, "op"));
        assertThat(r1.path("receipt").path("no").asText()).isEqualTo(r2.path("receipt").path("no").asText());
        Integer cnt = jdbc.queryForObject("SELECT COUNT(*) FROM receipt", Integer.class);
        assertThat(cnt).as("只生成一张入库单").isEqualTo(1);
        Integer idemCnt = jdbc.queryForObject("SELECT COUNT(*) FROM idempotency WHERE scope='RECEIPT' AND idem_key='rk-key'", Integer.class);
        assertThat(idemCnt).isEqualTo(1);
    }

    @Test
    void duplicateLineInOrder_rejected() {
        Sku s = sku("S1");
        Warehouse w = wh("W1");
        Supplier sup = supplier();
        assertThatThrownBy(() -> purchaseService.createOrder(new PurchaseService.CreateOrderCmd(
                sup.getId(), w.getId(), null, null,
                List.of(new PurchaseService.OrderLineCmd(s.getId(), BigDecimal.ONE, BigDecimal.ONE),
                        new PurchaseService.OrderLineCmd(s.getId(), BigDecimal.ONE, BigDecimal.ONE)))))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo("DUPLICATE_LINE_IN_REQUEST");
    }

    @Test
    void requisitionFlow_submitConvertOnce() {
        Sku s = sku("S1");
        Warehouse w = wh("W1");
        Supplier sup = supplier();
        Map<String, Object> pr = purchaseService.createRequisition("user", "急", List.of(
                new PurchaseService.PrLine(s.getId(), new BigDecimal("5"))));
        PurchaseRequisition req = (PurchaseRequisition) pr.get("requisition");
        assertThat(req.getStatus()).isEqualTo("DRAFT");
        purchaseService.submitRequisition(req.getNo());

        Map<String, Object> po = purchaseService.createOrder(new PurchaseService.CreateOrderCmd(
                sup.getId(), w.getId(), req.getNo(), LocalDate.now().plusDays(3),
                List.of(new PurchaseService.OrderLineCmd(s.getId(), new BigDecimal("5"), BigDecimal.ONE))));
        PurchaseOrder order = (PurchaseOrder) po.get("purchaseOrder");
        assertThat(order.getRequisitionNo()).isEqualTo(req.getNo());
        String prStatus = jdbc.queryForObject("SELECT status FROM purchase_requisition WHERE no=?", String.class, req.getNo());
        assertThat(prStatus).isEqualTo("CONVERTED");

        // 二次转单 → PR_STATUS_INVALID
        assertThatThrownBy(() -> purchaseService.createOrder(new PurchaseService.CreateOrderCmd(
                sup.getId(), w.getId(), req.getNo(), null,
                List.of(new PurchaseService.OrderLineCmd(s.getId(), BigDecimal.ONE, BigDecimal.ONE)))))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo("PR_STATUS_INVALID");
    }

    // ---- helpers ----

    private Long orderLineId(String orderNo, Long skuId) {
        return jdbc.queryForObject(
                "SELECT l.id FROM purchase_order_line l JOIN purchase_order o ON o.id=l.order_id " +
                        "WHERE o.no=? AND l.sku_id=?", Long.class, orderNo, skuId);
    }

    private Long lineIdOf(String receiptNo) {
        return jdbc.queryForObject(
                "SELECT l.id FROM receipt_line l JOIN receipt r ON r.id=l.receipt_id WHERE r.no=? ORDER BY l.id LIMIT 1",
                Long.class, receiptNo);
    }

    private int ledgerCount(String bizNo, String bizType) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM inventory_ledger WHERE biz_no=? AND biz_type=?",
                Integer.class, bizNo, bizType);
    }

    private BigDecimal qtyOf(String status) {
        BigDecimal v = jdbc.queryForObject(
                "SELECT COALESCE(SUM(qty_on_hand),0) FROM inventory WHERE status=?", BigDecimal.class, status);
        return v;
    }

    private BigDecimal unitCostOf(String status) {
        BigDecimal v = jdbc.queryForObject(
                "SELECT COALESCE(MAX(unit_cost),0) FROM inventory WHERE status=?", BigDecimal.class, status);
        return v;
    }

    private BigDecimal qtyAfter(String bizNo, String bizType) {
        return jdbc.queryForObject("SELECT qty_after FROM inventory_ledger WHERE biz_no=? AND biz_type=? ORDER BY id DESC LIMIT 1",
                BigDecimal.class, bizNo, bizType);
    }

    private String orderStatus(String orderNo) {
        return jdbc.queryForObject("SELECT status FROM purchase_order WHERE no=?", String.class, orderNo);
    }
}
