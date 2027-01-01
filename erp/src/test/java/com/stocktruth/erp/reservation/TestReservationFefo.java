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
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** P3：FEFO 选批顺序、全有或全无、过期批次不进候选。 */
class TestReservationFefo extends AbstractIntegrationTest {

    @Autowired ReservationService rsv;
    @Autowired InventoryService inv;

    private BigDecimal lockedOf(Long inventoryId) {
        return jdbc.queryForObject("SELECT qty_locked FROM inventory WHERE id=?", BigDecimal.class, inventoryId);
    }

    private Long invId(Long skuId, Long whId, Long batchId) {
        return jdbc.queryForObject(
                "SELECT id FROM inventory WHERE sku_id=? AND warehouse_id=? AND batch_id=? AND status='AVAILABLE'",
                Long.class, skuId, whId, batchId);
    }

    @Test
    void fefo_picksEarliestExpiryFirst_acrossTwoBatches() {
        Sku s = sku("F1");
        Warehouse w = wh("W1");
        LocalDate today = LocalDate.now();
        Batch a = batch(s.getId(), "A", today.minusDays(30), today.plusDays(30));   // 较早效期
        Batch b = batch(s.getId(), "B", today.minusDays(30), today.plusDays(90));   // 较晚效期
        inv.opening("seed", List.of(
                new OpeningLine(s.getId(), w.getId(), a.getId(), "AVAILABLE", new BigDecimal("50"), new BigDecimal("1")),
                new OpeningLine(s.getId(), w.getId(), b.getId(), "AVAILABLE", new BigDecimal("50"), new BigDecimal("1"))));

        Map<String, Object> created = rsv.create(s.getId(), w.getId(), new BigDecimal("70"), "DEMO", 900L, "tester");
        String no = (String) created.get("no");

        Long firstBatch = jdbc.queryForObject(
                "SELECT batch_id FROM reservation_line WHERE reservation_id=" +
                        "(SELECT id FROM reservation WHERE no=?) AND seq=1", Long.class, no);
        Long secondBatch = jdbc.queryForObject(
                "SELECT batch_id FROM reservation_line WHERE reservation_id=" +
                        "(SELECT id FROM reservation WHERE no=?) AND seq=2", Long.class, no);
        assertThat(firstBatch).as("seq=1 必须是较早效期批 A").isEqualTo(a.getId());
        assertThat(secondBatch).as("seq=2 是批 B").isEqualTo(b.getId());

        // 数量分配：A 锁满 50，B 锁 20
        BigDecimal aQty = jdbc.queryForObject(
                "SELECT qty FROM reservation_line WHERE reservation_id=(SELECT id FROM reservation WHERE no=?) AND seq=1",
                BigDecimal.class, no);
        BigDecimal bQty = jdbc.queryForObject(
                "SELECT qty FROM reservation_line WHERE reservation_id=(SELECT id FROM reservation WHERE no=?) AND seq=2",
                BigDecimal.class, no);
        assertThat(aQty).isEqualByComparingTo("50");
        assertThat(bQty).isEqualByComparingTo("20");

        // 锁定量落到对应台账行
        assertThat(lockedOf(invId(s.getId(), w.getId(), a.getId()))).isEqualByComparingTo("50");
        assertThat(lockedOf(invId(s.getId(), w.getId(), b.getId()))).isEqualByComparingTo("20");

        // 账实恒等式：锁定总量 == 未结预占行量合计
        BigDecimal mismatch = jdbc.queryForObject(
                "SELECT (SELECT COALESCE(SUM(qty_locked),0) FROM inventory WHERE status='AVAILABLE') " +
                        " - (SELECT COALESCE(SUM(l.qty),0) FROM reservation_line l JOIN reservation r ON r.id=l.reservation_id " +
                        "    WHERE r.status IN ('CREATED','COMMITTED'))", BigDecimal.class);
        assertThat(mismatch).as("锁定总量必须等于未结预占行量合计").isEqualByComparingTo("0");
    }

    @Test
    void allOrNothing_available60_request100_rejected_noDirtyLock() {
        Sku s = sku("F2");
        Warehouse w = wh("W2");
        Batch b = futureBatch(s.getId(), "B1");
        inv.opening("seed", List.of(new OpeningLine(
                s.getId(), w.getId(), b.getId(), "AVAILABLE", new BigDecimal("60"), new BigDecimal("1"))));

        assertThatThrownBy(() -> rsv.create(s.getId(), w.getId(), new BigDecimal("100"), "DEMO", 900L, "tester"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo("INSUFFICIENT_AVAILABLE"));

        BigDecimal locked = lockedOf(invId(s.getId(), w.getId(), b.getId()));
        assertThat(locked).as("整单失败不得留脏锁").isEqualByComparingTo("0");
        Integer rsvCount = jdbc.queryForObject("SELECT COUNT(*) FROM reservation", Integer.class);
        assertThat(rsvCount).as("失败就是没有这条单").isEqualTo(0);
    }

    @Test
    void expiredBatch_neverPicked_and_expiredAvailableReported() {
        Sku s = sku("F3");
        Warehouse w = wh("W3");
        LocalDate today = LocalDate.now();
        Batch expiredBatch = batch(s.getId(), "EXPIRED", today.minusDays(60), today.minusDays(1));
        // 直接手工插一条 AVAILABLE 且效期为昨天的台账行（绕过期初闸门，模拟脏数据）
        inv.opening("seed", List.of(new OpeningLine(
                s.getId(), w.getId(), expiredBatch.getId(), "PENDING_QC", new BigDecimal("30"), new BigDecimal("1"))));
        Long pendId = jdbc.queryForObject(
                "SELECT id FROM inventory WHERE sku_id=? AND warehouse_id=? AND batch_id=?",
                Long.class, s.getId(), w.getId(), expiredBatch.getId());
        jdbc.update("UPDATE inventory SET status='AVAILABLE' WHERE id=?", pendId);

        Map<String, Object> plan = rsv.fefoPlan(s.getId(), w.getId(), new BigDecimal("10"));
        assertThat((Boolean) plan.get("satisfiable")).as("过期批不进候选 → 不可满足").isFalse();
        assertThat(plan.get("shortage")).isEqualTo(new BigDecimal("10"));
        assertThat((BigDecimal) plan.get("expiredAvailableQty")).as("过期可用必须显式报出").isEqualByComparingTo("30");

        assertThatThrownBy(() -> rsv.create(s.getId(), w.getId(), new BigDecimal("10"), "DEMO", 900L, "tester"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo("INSUFFICIENT_AVAILABLE"));
    }
}
