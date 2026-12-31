package com.stocktruth.erp.stocktake;

import com.stocktruth.erp.AbstractIntegrationTest;
import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.inventory.InventoryService;
import com.stocktruth.erp.inventory.OpeningLine;
import com.stocktruth.erp.masterdata.Batch;
import com.stocktruth.erp.masterdata.Sku;
import com.stocktruth.erp.masterdata.Warehouse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class TestStocktakeConfirmIdempotent extends AbstractIntegrationTest {

    @Autowired InventoryService inv;
    @Autowired StocktakeService st;

    @Test
    void tenThreadsConfirmOnce_onlyTwoAdjust() throws Exception {
        Sku s1 = sku("S1");
        Warehouse w1 = wh("W1");
        Batch b1 = futureBatch(s1.getId(), "B1");
        Batch b2 = futureBatch(s1.getId(), "B2");
        Batch b3 = futureBatch(s1.getId(), "B3");
        inv.opening("seed", List.of(
                new OpeningLine(s1.getId(), w1.getId(), b1.getId(), "AVAILABLE", new BigDecimal("10"), BigDecimal.ZERO),
                new OpeningLine(s1.getId(), w1.getId(), b2.getId(), "AVAILABLE", new BigDecimal("20"), BigDecimal.ZERO),
                new OpeningLine(s1.getId(), w1.getId(), b3.getId(), "AVAILABLE", new BigDecimal("30"), BigDecimal.ZERO)
        ));

        Map<String, Object> created = st.create(w1.getId(), "并发盘", "tester");
        Stocktake s = (Stocktake) created.get("stocktake");
        @SuppressWarnings("unchecked")
        List<StocktakeLine> lines = (List<StocktakeLine>) created.get("lines");
        String no = s.getNo();

        List<StocktakeService.ConfirmLine> req = List.of(
                new StocktakeService.ConfirmLine(lines.get(0).getId(), new BigDecimal("8"), "LOST"),
                new StocktakeService.ConfirmLine(lines.get(1).getId(), new BigDecimal("22"), "MISCOUNT"),
                new StocktakeService.ConfirmLine(lines.get(2).getId(), new BigDecimal("30"), null)
        );

        int n = 10;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        AtomicInteger success = new AtomicInteger();
        ConcurrentLinkedQueue<String> errors = new ConcurrentLinkedQueue<>();
        for (int i = 0; i < n; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    st.confirm(no, req, "tester");
                    success.incrementAndGet();
                } catch (BizException e) {
                    errors.add(e.getCode());
                } catch (Throwable t) {
                    errors.add("OTHER:" + t);
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        done.await(30, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(success.get()).as("只应有一次确认成功").isEqualTo(1);
        assertThat(errors).as("其余均应为 STOCKTAKE_ALREADY_CONFIRMED").isNotEmpty()
                .allMatch(c -> c.equals("STOCKTAKE_ALREADY_CONFIRMED"));

        Integer adj = jdbc.queryForObject(
                "SELECT COUNT(*) FROM inventory_ledger WHERE biz_type='STOCKTAKE_ADJUST' AND biz_no=?", Integer.class, no);
        assertThat(adj).as("调整流水恰好 2 条").isEqualTo(2);

        String status = jdbc.queryForObject("SELECT status FROM stocktake WHERE no=?", String.class, no);
        assertThat(status).isEqualTo("CONFIRMED");
    }
}
