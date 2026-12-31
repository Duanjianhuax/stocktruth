package com.stocktruth.erp.purchase;

import com.stocktruth.erp.AbstractIntegrationTest;
import com.stocktruth.erp.inventory.InventoryService;
import com.stocktruth.erp.inventory.OpeningLine;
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

/**
 * CI 第二条线用的「核心断言」：与 ops/verify-p2.sql 等价，但用 JUnit 表达以便回归。
 * 既能在 H2 上跑（本地 mvn test），也能在 CI 的 mysql:8 service 上跑（注入 SPRING_DATASOURCE_* 环境变量）。
 */
class TestP2MySqlAssertions extends AbstractIntegrationTest {

    @Autowired PurchaseService purchaseService;
    @Autowired ReceiptService receiptService;
    @Autowired InventoryService inv;

    private Supplier supplier() {
        return masterData.createSupplier("SUPX", "断言供应商", null);
    }

    @Test
    void invariantsHoldAfterFullFlow() {
        Sku s = sku("SX");
        Warehouse w = wh("WX");
        Supplier sup = supplier();

        // 期初一行可用，制造移动加权场景
        var b0 = futureBatch(s.getId(), "BX");
        inv.opening("seed", List.of(new OpeningLine(
                s.getId(), w.getId(), b0.getId(), "AVAILABLE", new BigDecimal("10"), new BigDecimal("2"))));

        // 建单→确认
        Map<String, Object> po = purchaseService.createOrder(new PurchaseService.CreateOrderCmd(
                sup.getId(), w.getId(), null, LocalDate.now().plusDays(5),
                List.of(new PurchaseService.OrderLineCmd(s.getId(), new BigDecimal("10"), new BigDecimal("4")))));
        PurchaseOrder order = (PurchaseOrder) po.get("purchaseOrder");
        purchaseService.confirmOrder(order.getNo());
        Long lineId = jdbc.queryForObject(
                "SELECT l.id FROM purchase_order_line l WHERE l.order_id=(SELECT id FROM purchase_order WHERE no=?)",
                Long.class, order.getNo());

        // 收货 10 → 待检
        var batchCmd = new ReceiptService.BatchCmd(b0.getBatchNo(), b0.getProductionDate(), b0.getExpiryDate());
        Map<String, Object> rec = receiptService.createReceipt(new ReceiptService.ReceiptCmd(
                order.getNo(), null, w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(lineId, new BigDecimal("10"), new BigDecimal("4"), batchCmd))), "t");
        Receipt receipt = (Receipt) rec.get("receipt");
        Long recLineId = jdbc.queryForObject(
                "SELECT id FROM receipt_line WHERE receipt_id=(SELECT id FROM receipt WHERE no=?)", Long.class, receipt.getNo());

        // 质检 pass 6 fail 4
        receiptService.qc(receipt.getNo(),
                List.of(new ReceiptService.QcLineCmd(recLineId, new BigDecimal("6"), new BigDecimal("4"), "DAMAGED")), "t");

        // ---- 断言 1：台账行 qty_on_hand == 最近一条流水 qty_after ----
        Integer badLatest = jdbc.queryForObject(
                "SELECT COUNT(*) FROM inventory i JOIN inventory_ledger l ON l.inventory_id=i.id " +
                        "JOIN (SELECT inventory_id, MAX(id) mid FROM inventory_ledger GROUP BY inventory_id) m ON m.mid=l.id " +
                        "WHERE i.qty_on_hand <> l.qty_after", Integer.class);
        assertThat(badLatest).as("台账必须等于最近流水结后值").isEqualTo(0);

        // ---- 断言 2：每条流水 qty_after = 该行累计 qty_delta ----
        Integer badRunning = jdbc.queryForObject(
                "SELECT COUNT(*) FROM inventory_ledger l " +
                        "JOIN (SELECT a.id, (SELECT SUM(b.qty_delta) FROM inventory_ledger b " +
                        "      WHERE b.inventory_id=a.inventory_id AND b.id<=a.id) run FROM inventory_ledger a) r ON r.id=l.id " +
                        "WHERE l.qty_after <> r.run", Integer.class);
        assertThat(badRunning).as("qty_after 必须累积自洽").isEqualTo(0);

        // ---- 断言 3：qty_locked 恒 0（P2 不动锁定量）----
        Integer locked = jdbc.queryForObject("SELECT COUNT(*) FROM inventory WHERE qty_locked <> 0", Integer.class);
        assertThat(locked).as("qty_locked 必须恒为 0").isEqualTo(0);

        // ---- 断言 4：无 IN_TRANSIT inventory 行（在途是计算值，不落台账）----
        Integer inTransitRows = jdbc.queryForObject("SELECT COUNT(*) FROM inventory WHERE status='IN_TRANSIT'", Integer.class);
        assertThat(inTransitRows).as("在途不得落 inventory").isEqualTo(0);

        // ---- 断言 5：质检 PASS/FAIL 各两条流水 ----
        Integer passOut = jdbc.queryForObject("SELECT COUNT(*) FROM inventory_ledger WHERE biz_no=? AND biz_type='QC_PASS_OUT'", Integer.class, receipt.getNo());
        Integer passIn = jdbc.queryForObject("SELECT COUNT(*) FROM inventory_ledger WHERE biz_no=? AND biz_type='QC_PASS_IN'", Integer.class, receipt.getNo());
        Integer failOut = jdbc.queryForObject("SELECT COUNT(*) FROM inventory_ledger WHERE biz_no=? AND biz_type='QC_FAIL_OUT'", Integer.class, receipt.getNo());
        Integer failIn = jdbc.queryForObject("SELECT COUNT(*) FROM inventory_ledger WHERE biz_no=? AND biz_type='QC_FAIL_IN'", Integer.class, receipt.getNo());
        assertThat(passOut).isEqualTo(1);
        assertThat(passIn).isEqualTo(1);
        assertThat(failOut).isEqualTo(1);
        assertThat(failIn).isEqualTo(1);

        // ---- 断言 6：可用 10+6=16，待检 0，残次 4 ----
        BigDecimal avail = jdbc.queryForObject("SELECT COALESCE(SUM(qty_on_hand),0) FROM inventory WHERE status='AVAILABLE'", BigDecimal.class);
        BigDecimal pend = jdbc.queryForObject("SELECT COALESCE(SUM(qty_on_hand),0) FROM inventory WHERE status='PENDING_QC'", BigDecimal.class);
        BigDecimal defect = jdbc.queryForObject("SELECT COALESCE(SUM(qty_on_hand),0) FROM inventory WHERE status='DEFECTIVE'", BigDecimal.class);
        assertThat(avail).isEqualByComparingTo("16");
        assertThat(pend).isEqualByComparingTo("0");
        assertThat(defect).isEqualByComparingTo("4");

        // ---- 断言 7：in-transit 报表为 0（订单已收满）----
        BigDecimal inTransit = purchaseService.inTransitOfOrder(order.getId());
        assertThat(inTransit).isEqualByComparingTo("0");
    }
}
