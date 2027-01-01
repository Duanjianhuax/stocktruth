package com.stocktruth.erp.reservation;

import com.stocktruth.erp.AbstractIntegrationTest;
import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.common.IdempotencyService;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * §10-6/7/8/9 状态机 + 幂等 + 发货：
 * 非法迁移一律 4xx（按 §4.5 迁移表），且状态/锁量不变；
 * 发货 COMMITTED→SHIPPED 时 qty_on_hand 与 qty_locked 同减；
 * SHIPPED 再 DELETE = 409（这是 v1.1 定案，不是 200 回放）。
 */
class TestReservationStateMachine extends AbstractIntegrationTest {

    @Autowired ReservationService rsv;
    @Autowired InventoryService inv;
    @Autowired IdempotencyService idem;

    private Long invIdOf(Sku s, Warehouse w, Batch b) {
        return jdbc.queryForObject(
                "SELECT id FROM inventory WHERE sku_id=? AND warehouse_id=? AND batch_id=?",
                Long.class, s.getId(), w.getId(), b.getId());
    }

    private BigDecimal lockedOf(Long inventoryId) {
        return jdbc.queryForObject("SELECT qty_locked FROM inventory WHERE id=?", BigDecimal.class, inventoryId);
    }

    private BigDecimal onHandOf(Long inventoryId) {
        return jdbc.queryForObject("SELECT qty_on_hand FROM inventory WHERE id=?", BigDecimal.class, inventoryId);
    }

    private String statusOf(String no) {
        return jdbc.queryForObject("SELECT status FROM reservation WHERE no=?", String.class, no);
    }

    /** seed：一个 SKU/仓/批，现货 100，返回 (no of a CREATED reservation qty=20, inventoryId)。 */
    private record Seeded(String no, Long invId) {}

    private Seeded seedCreated(Sku s, Warehouse w, Batch b, String qty) {
        inv.opening("seed", List.of(new OpeningLine(
                s.getId(), w.getId(), b.getId(), "AVAILABLE", new BigDecimal("100"), new BigDecimal("1"))));
        Long invId = invIdOf(s, w, b);
        String no = (String) rsv.create(s.getId(), w.getId(), new BigDecimal(qty), "MANUAL", 900L, "t").get("no");
        return new Seeded(no, invId);
    }

    // ---- 非法迁移四连：断言抛 409 且状态与锁不动 ----

    @Test
    void illegal_createdToShipped_409_statusAndLockUnchanged() {
        Sku s = sku("M1"); Warehouse w = wh("M1"); Batch b = futureBatch(s.getId(), "MB");
        Seeded x = seedCreated(s, w, b, "20");
        BigDecimal lockBefore = lockedOf(x.invId());

        assertThatThrownBy(() -> rsv.ship(x.no()))
                .isInstanceOf(BizException.class)
                .satisfies(e -> {
                    assertThat(((BizException) e).getHttpStatus()).isEqualTo(409);
                    assertThat(((BizException) e).getCode()).isEqualTo("RESERVATION_STATUS_INVALID");
                });
        assertThat(statusOf(x.no())).as("CREATED 不变").isEqualTo("CREATED");
        assertThat(lockedOf(x.invId())).as("锁量不变").isEqualByComparingTo(lockBefore);
    }

    @Test
    void illegal_shippedToDelete_409_statusAndLockUnchanged() {
        Sku s = sku("M2"); Warehouse w = wh("M2"); Batch b = futureBatch(s.getId(), "MB");
        Seeded x = seedCreated(s, w, b, "20");
        rsv.commit(x.no());
        rsv.ship(x.no());
        assertThat(statusOf(x.no())).isEqualTo("SHIPPED");
        BigDecimal lockAfterShip = lockedOf(x.invId());

        assertThatThrownBy(() -> rsv.release(x.no()))
                .isInstanceOf(BizException.class)
                .satisfies(e -> {
                    assertThat(((BizException) e).getHttpStatus()).as("SHIPPED→DELETE 必须是 409（v1.1 定案）").isEqualTo(409);
                    assertThat(((BizException) e).getCode()).isEqualTo("RESERVATION_STATUS_INVALID");
                });
        assertThat(statusOf(x.no())).as("SHIPPED 不变").isEqualTo("SHIPPED");
        assertThat(lockedOf(x.invId())).as("锁量不变").isEqualByComparingTo(lockAfterShip);
    }

    @Test
    void illegal_expiredToCommit_409_statusAndLockUnchanged() {
        Sku s = sku("M3"); Warehouse w = wh("M3"); Batch b = futureBatch(s.getId(), "MB");
        Seeded x = seedCreated(s, w, b, "20");
        jdbc.update("UPDATE reservation SET expires_at=? WHERE no=?", LocalDateTime.now().minusMinutes(1), x.no());
        rsv.get(x.no());  // 懒过期 → EXPIRED
        assertThat(statusOf(x.no())).isEqualTo("EXPIRED");
        assertThat(lockedOf(x.invId())).as("过期已解锁").isEqualByComparingTo("0");

        assertThatThrownBy(() -> rsv.commit(x.no()))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getHttpStatus()).isEqualTo(409));
        assertThat(statusOf(x.no())).as("EXPIRED 不变").isEqualTo("EXPIRED");
        assertThat(lockedOf(x.invId())).isEqualByComparingTo("0");
    }

    @Test
    void illegal_committedToCommit_409_statusAndLockUnchanged() {
        Sku s = sku("M4"); Warehouse w = wh("M4"); Batch b = futureBatch(s.getId(), "MB");
        Seeded x = seedCreated(s, w, b, "20");
        rsv.commit(x.no());
        BigDecimal lockBefore = lockedOf(x.invId());

        assertThatThrownBy(() -> rsv.commit(x.no()))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getHttpStatus()).isEqualTo(409));
        assertThat(statusOf(x.no())).as("COMMITTED 不变").isEqualTo("COMMITTED");
        assertThat(lockedOf(x.invId())).as("锁量不变").isEqualByComparingTo(lockBefore);
    }

    // ---- 幂等 + 发货 ----

    @Test
    void createIdempotent_sameKey_sameNo_locksOnceOnly() {
        Sku s = sku("I1"); Warehouse w = wh("I1"); Batch b = futureBatch(s.getId(), "IB");
        inv.opening("seed", List.of(new OpeningLine(
                s.getId(), w.getId(), b.getId(), "AVAILABLE", new BigDecimal("100"), new BigDecimal("1"))));
        Long invId = invIdOf(s, w, b);
        var req = new ReservationController.CreateReq(s.getId(), w.getId(), new BigDecimal("12"), "MANUAL", 900L);

        Map<String, Object> first = (Map<String, Object>) toMap(idem.execute("RESERVATION_CREATE", "idem-1", req,
                () -> rsv.create(s.getId(), w.getId(), new BigDecimal("12"), "MANUAL", 900L, "t")));
        Map<String, Object> replay = (Map<String, Object>) toMap(idem.execute("RESERVATION_CREATE", "idem-1", req,
                () -> rsv.create(s.getId(), w.getId(), new BigDecimal("12"), "MANUAL", 900L, "t")));

        assertThat(replay.get("no")).as("重放同一单号").isEqualTo(first.get("no"));
        assertThat(lockedOf(invId)).as("只锁一次（+12），不是 +24").isEqualByComparingTo("12");
        Integer cnt = jdbc.queryForObject("SELECT COUNT(*) FROM reservation", Integer.class);
        assertThat(cnt).as("库里只有 1 张预占单").isEqualTo(1);
    }

    @Test
    void releaseTwice_secondIsReplay200_lockStaysZero_singleReleaseLedger() {
        Sku s = sku("R1"); Warehouse w = wh("R1"); Batch b = futureBatch(s.getId(), "RB");
        Seeded x = seedCreated(s, w, b, "20");

        Map<String, Object> first = rsv.release(x.no());
        assertThat(first.get("status")).isEqualTo("RELEASED");
        assertThat(lockedOf(x.invId())).as("释放后锁量归零").isEqualByComparingTo("0");

        Map<String, Object> second = rsv.release(x.no());  // 再 DELETE：RELEASED → 幂等回放 200
        assertThat(second.get("status")).as("重放仍是 RELEASED").isEqualTo("RELEASED");
        assertThat(lockedOf(x.invId())).as("锁量不变成负").isEqualByComparingTo("0");
        Integer ledgers = jdbc.queryForObject(
                "SELECT COUNT(*) FROM inventory_ledger WHERE biz_type='RSV_RELEASE' AND biz_no=?", Integer.class, x.no());
        assertThat(ledgers).as("只落一条 RSV_RELEASE 流水").isEqualTo(1);
    }

    @Test
    void ship_committed_deductsOnHandAndLock_writesShipOut() {
        Sku s = sku("H1"); Warehouse w = wh("H1"); Batch b = futureBatch(s.getId(), "HB");
        Seeded x = seedCreated(s, w, b, "30");
        rsv.commit(x.no());
        assertThat(onHandOf(x.invId())).isEqualByComparingTo("100");
        assertThat(lockedOf(x.invId())).isEqualByComparingTo("30");

        Map<String, Object> shipped = rsv.ship(x.no());
        assertThat(shipped.get("status")).isEqualTo("SHIPPED");
        assertThat(onHandOf(x.invId())).as("发货扣现货 100-30=70").isEqualByComparingTo("70");
        assertThat(lockedOf(x.invId())).as("发货后锁量归零").isEqualByComparingTo("0");

        BigDecimal qtyDelta = jdbc.queryForObject(
                "SELECT qty_delta FROM inventory_ledger WHERE biz_type='SHIP_OUT' AND biz_no=?", BigDecimal.class, x.no());
        BigDecimal lockDelta = jdbc.queryForObject(
                "SELECT lock_delta FROM inventory_ledger WHERE biz_type='SHIP_OUT' AND biz_no=?", BigDecimal.class, x.no());
        BigDecimal qtyAfter = jdbc.queryForObject(
                "SELECT qty_after FROM inventory_ledger WHERE biz_type='SHIP_OUT' AND biz_no=?", BigDecimal.class, x.no());
        assertThat(qtyDelta).isEqualByComparingTo("-30");
        assertThat(lockDelta).isEqualByComparingTo("-30");
        assertThat(qtyAfter).isEqualByComparingTo("70");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> toMap(com.fasterxml.jackson.databind.JsonNode node) {
        return new com.fasterxml.jackson.databind.ObjectMapper().convertValue(node, Map.class);
    }
}
