package com.stocktruth.erp.reservation;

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
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * §10-3 不超卖：50 线程各抢 3 件，单批次 qty_on_hand=100。
 * 唯一不超卖的保证是 lockQty 的 WHERE qty_on_hand - qty_locked >= delta；
 * 这里断言：成功锁定量 = 3×成功数、锁定量 <= 现货、每单全有或全无、失败一律 INSUFFICIENT_AVAILABLE。
 * 理论上限 floor(100/3)=33；受版本重试竞争，允许落在 30~33，低于 30 判定为回归。
 */
class TestReservationConcurrency extends AbstractIntegrationTest {

    @Autowired ReservationService rsv;
    @Autowired InventoryService inv;

    @Test
    void fiftyThreads_eachReserve3_from100_noOversell() throws Exception {
        Sku s = sku("C1");
        Warehouse w = wh("C1");
        Batch b = futureBatch(s.getId(), "CB");
        inv.opening("seed", List.of(new OpeningLine(
                s.getId(), w.getId(), b.getId(), "AVAILABLE", new BigDecimal("100"), new BigDecimal("1"))));
        Long inventoryId = jdbc.queryForObject(
                "SELECT id FROM inventory WHERE sku_id=? AND warehouse_id=? AND batch_id=?",
                Long.class, s.getId(), w.getId(), b.getId());

        int n = 50;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        AtomicInteger success = new AtomicInteger();
        ConcurrentLinkedQueue<String> otherErrors = new ConcurrentLinkedQueue<>();
        for (int i = 0; i < n; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    rsv.create(s.getId(), w.getId(), new BigDecimal("3"), "STRESS", 900L, "load");
                    success.incrementAndGet();
                } catch (BizException e) {
                    if (!"INSUFFICIENT_AVAILABLE".equals(e.getCode())) {
                        otherErrors.add(e.getCode() + ":" + e.getMessage());
                    }
                } catch (Throwable t) {
                    otherErrors.add("OTHER:" + t);
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        done.await(60, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(otherErrors).as("失败只能是 INSUFFICIENT_AVAILABLE，不可有其它异常: " + otherErrors).isEmpty();

        BigDecimal locked = jdbc.queryForObject("SELECT qty_locked FROM inventory WHERE id=?", BigDecimal.class, inventoryId);
        BigDecimal onHand = jdbc.queryForObject("SELECT qty_on_hand FROM inventory WHERE id=?", BigDecimal.class, inventoryId);

        int ok = success.get();
        System.out.println("[P3并发] 50 线程抢 100 件/每单 3 件 → 成功 " + ok + " 单，锁定 " + locked + "，现货 " + onHand);

        assertThat(ok).as("理论上限 floor(100/3)=33，低于 30 视为回归").isBetween(30, 33);
        assertThat(locked).as("锁定总量必须 = 3 × 成功数（全有或全无）")
                .isEqualByComparingTo(new BigDecimal(ok * 3));
        assertThat(onHand.subtract(locked)).as("现货 - 锁定 必须 >= 0（绝不超卖）").isGreaterThanOrEqualTo(BigDecimal.ZERO);

        // 账实恒等式：锁定总量 == 未结预占行量
        BigDecimal mismatch = jdbc.queryForObject(
                "SELECT (SELECT COALESCE(SUM(qty_locked),0) FROM inventory WHERE status='AVAILABLE') " +
                        " - (SELECT COALESCE(SUM(l.qty),0) FROM reservation_line l JOIN reservation r ON r.id=l.reservation_id " +
                        "    WHERE r.status IN ('CREATED','COMMITTED'))", BigDecimal.class);
        assertThat(mismatch).as("锁定总量必须等于未结预占行量合计").isEqualByComparingTo("0");

        Integer created = jdbc.queryForObject("SELECT COUNT(*) FROM reservation WHERE status='CREATED'", Integer.class);
        assertThat(created).as("成功建单数 = 成功数，无残单").isEqualTo(ok);
    }
}
