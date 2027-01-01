package com.stocktruth.erp.reservation;

import com.stocktruth.erp.AbstractIntegrationTest;
import com.stocktruth.erp.inventory.InventoryService;
import com.stocktruth.erp.inventory.OpeningLine;
import com.stocktruth.erp.masterdata.Batch;
import com.stocktruth.erp.masterdata.Sku;
import com.stocktruth.erp.masterdata.Warehouse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * §10-4/5 TTL：懒过期（GET/commit 进单即判）+ 定时清扫，两条路都就地 EXPIRED 并解锁。
 * COMMITTED 永不因 TTL 过期。
 */
class TestReservationTtl extends AbstractIntegrationTest {

    @Autowired ReservationService rsv;
    @Autowired InventoryService inv;

    private Long invIdOf(Sku s, Warehouse w, Batch b) {
        return jdbc.queryForObject(
                "SELECT id FROM inventory WHERE sku_id=? AND warehouse_id=? AND batch_id=?",
                Long.class, s.getId(), w.getId(), b.getId());
    }

    private BigDecimal lockedOf(Long inventoryId) {
        return jdbc.queryForObject("SELECT qty_locked FROM inventory WHERE id=?", BigDecimal.class, inventoryId);
    }

    /** 把某单的过期时间拨到过去，模拟"已到期但清扫还没扫到"。 */
    private void forceExpired(String no) {
        jdbc.update("UPDATE reservation SET expires_at=? WHERE no=?",
                LocalDateTime.now().minusMinutes(1), no);
    }

    @Test
    void lazyExpireOnGet_unlocksAndWritesRsvExpireLedger() {
        Sku s = sku("T1");
        Warehouse w = wh("T1");
        Batch b = futureBatch(s.getId(), "TB");
        inv.opening("seed", List.of(new OpeningLine(
                s.getId(), w.getId(), b.getId(), "AVAILABLE", new BigDecimal("40"), new BigDecimal("1"))));
        Long invId = invIdOf(s, w, b);

        String no = (String) rsv.create(s.getId(), w.getId(), new BigDecimal("25"), "DEMO", 900L, "t").get("no");
        assertThat(lockedOf(invId)).isEqualByComparingTo("25");

        forceExpired(no);
        Map<String, Object> d = rsv.get(no);  // 进入即懒过期

        assertThat(d.get("status")).as("懒过期后即 EXPIRED").isEqualTo("EXPIRED");
        assertThat(d.get("releaseReason")).as("过期原因 TTL").isEqualTo("TTL");
        assertThat(lockedOf(invId)).as("过期须解锁，锁定量归零").isEqualByComparingTo("0");

        BigDecimal expireDelta = jdbc.queryForObject(
                "SELECT COALESCE(SUM(lock_delta),0) FROM inventory_ledger WHERE biz_type='RSV_EXPIRE' AND biz_no=?",
                BigDecimal.class, no);
        assertThat(expireDelta).as("RSV_EXPIRE 流水锁定变化必须是 -qty").isEqualByComparingTo("-25");
    }

    @Test
    void sweepExpiresDueOnly_committedSurvives() {
        Sku s = sku("T2");
        Warehouse w = wh("T2");
        Batch b = futureBatch(s.getId(), "TB");
        inv.opening("seed", List.of(new OpeningLine(
                s.getId(), w.getId(), b.getId(), "AVAILABLE", new BigDecimal("100"), new BigDecimal("1"))));
        Long invId = invIdOf(s, w, b);

        String createdNo = (String) rsv.create(s.getId(), w.getId(), new BigDecimal("10"), "DEMO", 900L, "t").get("no");
        String committedNo = (String) rsv.create(s.getId(), w.getId(), new BigDecimal("15"), "DEMO", 900L, "t").get("no");
        rsv.commit(committedNo);
        forceExpired(createdNo);
        forceExpired(committedNo);

        int swept = rsv.expireDue(LocalDateTime.now(), 200);
        assertThat(swept).as("清扫只扫到到期 CREATED，COMMITTED 不扫").isEqualTo(1);
        assertThat((String) rsv.detail(createdNo).get("status")).isEqualTo("EXPIRED");
        assertThat((String) rsv.detail(committedNo).get("status"))
                .as("COMMITTED 永不因 TTL 过期").isEqualTo("COMMITTED");
        assertThat(lockedOf(invId)).as("只剩 COMMITTED 的 15 仍锁着").isEqualByComparingTo("15");
    }
}
