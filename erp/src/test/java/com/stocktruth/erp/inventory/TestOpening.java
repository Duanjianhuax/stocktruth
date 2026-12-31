package com.stocktruth.erp.inventory;

import com.stocktruth.erp.AbstractIntegrationTest;
import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.common.IdempotencyService;
import com.stocktruth.erp.masterdata.Batch;
import com.stocktruth.erp.masterdata.Sku;
import com.stocktruth.erp.masterdata.Warehouse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TestOpening extends AbstractIntegrationTest {

    @Autowired InventoryService service;
    @Autowired IdempotencyService idempotency;
    @Autowired ObjectMapper objectMapper;

    @Test
    void opening_2sku_2wh_3batch_correctLedger() {
        Sku s1 = sku("S1"), s2 = sku("S2");
        Warehouse w1 = wh("W1"), w2 = wh("W2");
        Batch b1 = futureBatch(s1.getId(), "B1");
        Batch b2 = futureBatch(s1.getId(), "B2");
        Batch b3 = futureBatch(s2.getId(), "B3");

        List<OpeningLine> lines = List.of(
                new OpeningLine(s1.getId(), w1.getId(), b1.getId(), "AVAILABLE", new BigDecimal("10"), new BigDecimal("5.5")),
                new OpeningLine(s1.getId(), w2.getId(), b1.getId(), "AVAILABLE", new BigDecimal("20"), new BigDecimal("5.5")),
                new OpeningLine(s1.getId(), w1.getId(), b2.getId(), "PENDING_QC", new BigDecimal("30"), new BigDecimal("5.5")),
                new OpeningLine(s2.getId(), w1.getId(), b3.getId(), "AVAILABLE", new BigDecimal("40"), new BigDecimal("9"))
        );
        OpeningResult res = service.opening("op1", lines);

        Integer invCount = jdbc.queryForObject("SELECT COUNT(*) FROM inventory", Integer.class);
        assertThat(invCount).isEqualTo(4);
        Integer ledCount = jdbc.queryForObject("SELECT COUNT(*) FROM inventory_ledger WHERE biz_type='OPENING'", Integer.class);
        assertThat(ledCount).isEqualTo(4);

        // 每行 qty_after 与台账一致
        for (OpeningLineResult r : res.lines()) {
            BigDecimal qtyAfter = jdbc.queryForObject(
                    "SELECT qty_after FROM inventory_ledger WHERE inventory_id=?", BigDecimal.class, r.inventoryId());
            BigDecimal onHand = jdbc.queryForObject(
                    "SELECT qty_on_hand FROM inventory WHERE id=?", BigDecimal.class, r.inventoryId());
            assertThat(qtyAfter).isEqualByComparingTo(onHand);
        }
    }

    @Test
    void expiredBatchAvailableRejected_pendingQcAllowed() {
        Sku s1 = sku("S1");
        Warehouse w1 = wh("W1");
        Batch expired = batch(s1.getId(), "EXP", java.time.LocalDate.now().minusDays(60),
                java.time.LocalDate.now().minusDays(1));

        assertThatThrownBy(() -> service.opening("e1", List.of(
                new OpeningLine(s1.getId(), w1.getId(), expired.getId(), "AVAILABLE", new BigDecimal("5"), BigDecimal.ZERO))))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo("EXPIRED_BATCH_NOT_ALLOWED");

        OpeningResult ok = service.opening("e2", List.of(
                new OpeningLine(s1.getId(), w1.getId(), expired.getId(), "PENDING_QC", new BigDecimal("5"), BigDecimal.ZERO)));
        assertThat(ok.bizNo()).startsWith("OP");
        Integer cnt = jdbc.queryForObject("SELECT COUNT(*) FROM inventory WHERE status='PENDING_QC'", Integer.class);
        assertThat(cnt).isEqualTo(1);
    }

    @Test
    void duplicateLineInRequest() {
        Sku s1 = sku("S1"); Warehouse w1 = wh("W1"); Batch b1 = futureBatch(s1.getId(), "B1");
        OpeningLine line = new OpeningLine(s1.getId(), w1.getId(), b1.getId(), "AVAILABLE", new BigDecimal("5"), BigDecimal.ZERO);
        assertThatThrownBy(() -> service.opening("d1", List.of(line, line)))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo("DUPLICATE_LINE_IN_REQUEST");
    }

    @Test
    void alreadyExists_rejectsNoAccumulation() {
        Sku s1 = sku("S1"); Warehouse w1 = wh("W1"); Batch b1 = futureBatch(s1.getId(), "B1");
        OpeningLine line = new OpeningLine(s1.getId(), w1.getId(), b1.getId(), "AVAILABLE", new BigDecimal("5"), BigDecimal.ZERO);
        service.opening("a1", List.of(line));
        assertThatThrownBy(() -> service.opening("a2", List.of(line)))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo("INVENTORY_ALREADY_EXISTS");
        BigDecimal qty = jdbc.queryForObject("SELECT qty_on_hand FROM inventory", BigDecimal.class);
        assertThat(qty).isEqualByComparingTo("5");
    }

    @Test
    void batchSkuMismatch() {
        Sku s1 = sku("S1"), s2 = sku("S2");
        Warehouse w1 = wh("W1");
        Batch b2 = futureBatch(s2.getId(), "B2");
        assertThatThrownBy(() -> service.opening("m1", List.of(
                new OpeningLine(s1.getId(), w1.getId(), b2.getId(), "AVAILABLE", new BigDecimal("5"), BigDecimal.ZERO))))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo("BATCH_SKU_MISMATCH");
    }

    @Test
    void idempotent_sameKeySameBizNo() throws Exception {
        Sku s1 = sku("S1"); Warehouse w1 = wh("W1"); Batch b1 = futureBatch(s1.getId(), "B1");
        List<OpeningLine> lines = List.of(
                new OpeningLine(s1.getId(), w1.getId(), b1.getId(), "AVAILABLE", new BigDecimal("5"), BigDecimal.ZERO));
        OpeningReq req = new OpeningReq(lines);
        OpeningResult r1 = objectMapper.treeToValue(
                idempotency.execute("OPENING", "idem-x", req, () -> service.opening("op", lines)), OpeningResult.class);
        OpeningResult r2 = objectMapper.treeToValue(
                idempotency.execute("OPENING", "idem-x", req, () -> service.opening("op", lines)), OpeningResult.class);
        assertThat(r1.bizNo()).isEqualTo(r2.bizNo());
        Integer led = jdbc.queryForObject("SELECT COUNT(*) FROM inventory_ledger", Integer.class);
        assertThat(led).isEqualTo(1);
    }

    record OpeningReq(List<OpeningLine> lines) {}

    @Test
    void concurrentOpeningSameKey_10Threads() throws Exception {
        Sku s1 = sku("S1"); Warehouse w1 = wh("W1"); Batch b1 = futureBatch(s1.getId(), "B1");
        List<OpeningLine> lines = List.of(
                new OpeningLine(s1.getId(), w1.getId(), b1.getId(), "AVAILABLE", new BigDecimal("7"), BigDecimal.ZERO));
        OpeningReq req = new OpeningReq(lines);

        int n = 10;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        ConcurrentLinkedQueue<String> bizNos = new ConcurrentLinkedQueue<>();
        ConcurrentLinkedQueue<Throwable> errs = new ConcurrentLinkedQueue<>();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        for (int i = 0; i < n; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    OpeningResult r = objectMapper.treeToValue(
                            idempotency.execute("OPENING", "same-key", req,
                                    () -> service.opening("op", lines)), OpeningResult.class);
                    bizNos.add(r.bizNo());
                } catch (Throwable t) { errs.add(t); }
                finally { done.countDown(); }
            });
        }
        start.countDown();
        done.await(20, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(errs).as("并发同 key 不应出错: " + errs).isEmpty();
        assertThat(bizNos.stream().distinct().count()).isEqualTo(1);
        Integer led = jdbc.queryForObject("SELECT COUNT(*) FROM inventory_ledger", Integer.class);
        assertThat(led).as("只记一次账").isEqualTo(1);
        Integer idem = jdbc.queryForObject("SELECT COUNT(*) FROM idempotency WHERE scope='OPENING' AND idem_key='same-key'", Integer.class);
        assertThat(idem).as("幂等记录恰好一条").isEqualTo(1);
    }
}
