package com.stocktruth.erp.purchase;

import com.stocktruth.erp.AbstractIntegrationTest;
import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.common.IdempotencyService;
import com.stocktruth.erp.masterdata.Sku;
import com.stocktruth.erp.masterdata.Supplier;
import com.stocktruth.erp.masterdata.Warehouse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** §8-9 并发三测：收货同 key、质检并发、四类单号并发取号。 */
class TestPurchaseConcurrency extends AbstractIntegrationTest {

    @Autowired PurchaseService purchaseService;
    @Autowired ReceiptService receiptService;
    @Autowired IdempotencyService idem;
    @Autowired com.stocktruth.erp.common.DocNoGenerator docNo;

    private Supplier supplier() {
        return masterData.createSupplier("SUP1", "供应商一", null);
    }

    private String confirmedOrder(Sku s, Warehouse w) {
        Supplier sup = supplier();
        Map<String, Object> po = purchaseService.createOrder(new PurchaseService.CreateOrderCmd(
                sup.getId(), w.getId(), null, null,
                List.of(new PurchaseService.OrderLineCmd(s.getId(), new BigDecimal("10"), new BigDecimal("3")))));
        PurchaseOrder order = (PurchaseOrder) po.get("purchaseOrder");
        purchaseService.confirmOrder(order.getNo());
        return order.getNo();
    }

    private Long orderLineId(String orderNo, Long skuId) {
        return jdbc.queryForObject(
                "SELECT l.id FROM purchase_order_line l JOIN purchase_order o ON o.id=l.order_id WHERE o.no=? AND l.sku_id=?",
                Long.class, orderNo, skuId);
    }

    @Test
    void tenThreadsSameKeyReceipt_onlyOneReceipt() throws Exception {
        Sku s = sku("S1");
        Warehouse w = wh("W1");
        String orderNo = confirmedOrder(s, w);
        Long lineId = orderLineId(orderNo, s.getId());
        LocalDate exp = LocalDate.now().plusDays(180);
        ReceiptService.ReceiptCmd cmd = new ReceiptService.ReceiptCmd(orderNo, null, w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(lineId, new BigDecimal("10"), new BigDecimal("3"),
                        new ReceiptService.BatchCmd("B1", exp.minusDays(30), exp))));

        int n = 10;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        ConcurrentLinkedQueue<Throwable> errs = new ConcurrentLinkedQueue<>();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        for (int i = 0; i < n; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    idem.execute("RECEIPT", "same-rk", cmd, () -> receiptService.createReceipt(cmd, "op"));
                } catch (Throwable t) { errs.add(t); }
                finally { done.countDown(); }
            });
        }
        start.countDown();
        done.await(30, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(errs).as("并发同 key 不应出错: " + errs).isEmpty();
        Integer receipts = jdbc.queryForObject("SELECT COUNT(*) FROM receipt", Integer.class);
        assertThat(receipts).as("只有一张入库单").isEqualTo(1);
        Integer recvLedges = jdbc.queryForObject("SELECT COUNT(*) FROM inventory_ledger WHERE biz_type='RECEIPT'", Integer.class);
        assertThat(recvLedges).as("一组收货流水（1 行）").isEqualTo(1);
    }

    @Test
    void tenThreadsQc_onlyOnceApplied_twoLedgers() throws Exception {
        Sku s = sku("S1");
        Warehouse w = wh("W1");
        String orderNo = confirmedOrder(s, w);
        Long lineId = orderLineId(orderNo, s.getId());
        LocalDate exp = LocalDate.now().plusDays(180);
        Map<String, Object> rec = receiptService.createReceipt(new ReceiptService.ReceiptCmd(orderNo, null, w.getId(),
                List.of(new ReceiptService.ReceiptLineCmd(lineId, new BigDecimal("10"), new BigDecimal("3"),
                        new ReceiptService.BatchCmd("B1", exp.minusDays(30), exp)))), "op");
        Receipt receipt = (Receipt) rec.get("receipt");
        Long recLineId = jdbc.queryForObject(
                "SELECT id FROM receipt_line WHERE receipt_id=(SELECT id FROM receipt WHERE no=?)", Long.class, receipt.getNo());

        // 全合格（pass=10 fail=0 → 两条流水）；10 线程并发判定
        var qcLines = List.of(new ReceiptService.QcLineCmd(recLineId, new BigDecimal("10"), BigDecimal.ZERO, null));
        int n = 10;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        AtomicInteger success = new AtomicInteger();
        ConcurrentLinkedQueue<String> codes = new ConcurrentLinkedQueue<>();
        for (int i = 0; i < n; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    receiptService.qc(receipt.getNo(), qcLines, "op");
                    success.incrementAndGet();
                } catch (BizException e) {
                    codes.add(e.getCode());
                } catch (Throwable t) {
                    codes.add("OTHER:" + t);
                } finally { done.countDown(); }
            });
        }
        start.countDown();
        done.await(30, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(success.get()).as("只应有一次判定成功").isEqualTo(1);
        assertThat(codes).isNotEmpty().allMatch(c -> c.equals("RECEIPT_ALREADY_QC"));
        // 全合格 → QC_PASS_OUT + QC_PASS_IN 恰两条
        Integer ledgers = jdbc.queryForObject(
                "SELECT COUNT(*) FROM inventory_ledger WHERE biz_no=? AND biz_type LIKE 'QC_%'", Integer.class, receipt.getNo());
        assertThat(ledgers).as("恰好两条质检流水").isEqualTo(2);
    }

    @Test
    void fourDocTypes_hundredThreadsNoDuplicate() throws Exception {
        jdbc.execute("DELETE FROM doc_seq");
        for (String type : new String[]{"XQ", "CG", "DH", "RK"}) {
            int n = 100;
            ExecutorService pool = Executors.newFixedThreadPool(32);
            ConcurrentLinkedQueue<String> nos = new ConcurrentLinkedQueue<>();
            ConcurrentLinkedQueue<Throwable> errs = new ConcurrentLinkedQueue<>();
            CountDownLatch start = new CountDownLatch(1);
            CountDownLatch done = new CountDownLatch(n);
            for (int i = 0; i < n; i++) {
                pool.submit(() -> {
                    try { start.await(); nos.add(docNo.next(type)); }
                    catch (Throwable t) { errs.add(t); }
                    finally { done.countDown(); }
                });
            }
            start.countDown();
            done.await(30, TimeUnit.SECONDS);
            pool.shutdownNow();
            assertThat(errs).as(type + " 取号异常: " + errs).isEmpty();
            assertThat(nos.stream().distinct().count()).as(type + " 单号必须唯一").isEqualTo(n);
        }
    }
}
