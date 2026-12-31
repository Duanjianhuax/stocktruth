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
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TestStocktake extends AbstractIntegrationTest {

    @Autowired InventoryService inv;
    @Autowired StocktakeService st;

    private void seed() {
        Sku s1 = sku("S1");
        Warehouse w1 = wh("W1");
        Batch b1 = futureBatch(s1.getId(), "B1");
        Batch b2 = futureBatch(s1.getId(), "B2");
        Batch b3 = futureBatch(s1.getId(), "B3");
        inv.opening("seed", List.of(
                new OpeningLine(s1.getId(), w1.getId(), b1.getId(), "AVAILABLE", new BigDecimal("10"), new BigDecimal("2")),
                new OpeningLine(s1.getId(), w1.getId(), b2.getId(), "AVAILABLE", new BigDecimal("20"), new BigDecimal("2")),
                new OpeningLine(s1.getId(), w1.getId(), b3.getId(), "AVAILABLE", new BigDecimal("30"), new BigDecimal("2"))
        ));
    }

    @Test
    void confirm_twoDiffsGenerated_ledgerFilledCorrectly() {
        seed();
        Long whId = jdbc.queryForObject("SELECT id FROM warehouse WHERE code='W1'", Long.class);
        Map<String, Object> created = st.create(whId, "月盘", "tester");
        Stocktake s = (Stocktake) created.get("stocktake");
        @SuppressWarnings("unchecked")
        List<StocktakeLine> lines = (List<StocktakeLine>) created.get("lines");
        assertThat(lines).hasSize(3);
        String no = s.getNo();
        assertThat(no).startsWith("ST");

        // 第1行差异 -3，第2行差异 +5，第3行无差异
        List<StocktakeService.ConfirmLine> req = List.of(
                new StocktakeService.ConfirmLine(lines.get(0).getId(), new BigDecimal("7"), "LOST"),
                new StocktakeService.ConfirmLine(lines.get(1).getId(), new BigDecimal("25"), "MISCOUNT"),
                new StocktakeService.ConfirmLine(lines.get(2).getId(), new BigDecimal("30"), null)
        );
        st.confirm(no, req, "tester");

        Integer adj = jdbc.queryForObject(
                "SELECT COUNT(*) FROM inventory_ledger WHERE biz_type='STOCKTAKE_ADJUST' AND biz_no=?", Integer.class, no);
        assertThat(adj).isEqualTo(2);

        // 台账变实盘
        // 验证差异行 ledger_id 回填，无差异行 ledger_id 为空
        Map<String, Object> detail = st.detail(no);
        @SuppressWarnings("unchecked")
        List<StocktakeLine> dbLines = (List<StocktakeLine>) detail.get("lines");
        assertThat(dbLines.get(0).getLedgerId()).isNotNull();
        assertThat(dbLines.get(1).getLedgerId()).isNotNull();
        assertThat(dbLines.get(2).getLedgerId()).isNull();

        BigDecimal q0 = jdbc.queryForObject(
                "SELECT qty_on_hand FROM inventory WHERE batch_id=?", BigDecimal.class, lines.get(0).getBatchId());
        assertThat(q0).isEqualByComparingTo("7");
        BigDecimal q1 = jdbc.queryForObject(
                "SELECT qty_on_hand FROM inventory WHERE batch_id=?", BigDecimal.class, lines.get(1).getBatchId());
        assertThat(q1).isEqualByComparingTo("25");
    }

    @Test
    void keepsLockedQty() {
        seed();
        Long whId = jdbc.queryForObject("SELECT id FROM warehouse WHERE code='W1'", Long.class);
        // 人为给第一条台账行设 locked=2，验证盘点后不变
        jdbc.update("UPDATE inventory SET qty_locked=2 WHERE id=(SELECT id FROM inventory ORDER BY id LIMIT 1)");
        Map<String, Object> created = st.create(whId, "盘", "tester");
        Stocktake s = (Stocktake) created.get("stocktake");
        @SuppressWarnings("unchecked")
        List<StocktakeLine> lines = (List<StocktakeLine>) created.get("lines");
        st.confirm(s.getNo(), List.of(
                new StocktakeService.ConfirmLine(lines.get(0).getId(), new BigDecimal("8"), "LOST")), "tester");
        BigDecimal locked = jdbc.queryForObject("SELECT qty_locked FROM inventory WHERE id=(SELECT id FROM inventory ORDER BY id LIMIT 1)", BigDecimal.class);
        assertThat(locked).as("盘点前后 qty_locked 不变").isEqualByComparingTo("2");
    }

    @Test
    void qtyBelowLocked_rejected() {
        seed();
        Long whId = jdbc.queryForObject("SELECT id FROM warehouse WHERE code='W1'", Long.class);
        jdbc.update("UPDATE inventory SET qty_locked=5 WHERE id=(SELECT id FROM inventory ORDER BY id LIMIT 1)");
        Map<String, Object> created = st.create(whId, "盘", "tester");
        Stocktake s = (Stocktake) created.get("stocktake");
        @SuppressWarnings("unchecked")
        List<StocktakeLine> lines = (List<StocktakeLine>) created.get("lines");
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                st.confirm(s.getNo(), List.of(
                        new StocktakeService.ConfirmLine(lines.get(0).getId(), new BigDecimal("3"), "LOST")), "tester"))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo("QTY_BELOW_LOCKED");
    }
}
