package com.stocktruth.erp.reservation;

import com.stocktruth.erp.AbstractIntegrationTest;
import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.inventory.InventoryService;
import com.stocktruth.erp.inventory.OpeningLine;
import com.stocktruth.erp.masterdata.Batch;
import com.stocktruth.erp.masterdata.Sku;
import com.stocktruth.erp.masterdata.Warehouse;
import com.stocktruth.erp.shipment.ShipmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * P4 §3.1 出库单据化：
 * 发货后在 ERP 侧生成 shipment + shipment_line，shipment_line.expiry_date 从预占行快照照抄（不 join batch）；
 * 一张预占只允许一张出库单（uk_ship_rsv 兜底），换幂等键重复发货 → 409 SHIPMENT_ALREADY_EXISTS 且不产生第二张。
 */
class TestShipment extends AbstractIntegrationTest {

    @Autowired ReservationService rsv;
    @Autowired InventoryService inv;
    @Autowired ShipmentService shipmentService;

    private record Seeded(String no, Long invId) {}

    private Seeded seedCommitted(Sku s, Warehouse w, Batch b, String qty) {
        inv.opening("seed", List.of(new OpeningLine(
                s.getId(), w.getId(), b.getId(), "AVAILABLE", new BigDecimal("100"), new BigDecimal("1.2"))));
        Long invId = jdbc.queryForObject(
                "SELECT id FROM inventory WHERE sku_id=? AND warehouse_id=? AND batch_id=?",
                Long.class, s.getId(), w.getId(), b.getId());
        String no = (String) rsv.create(s.getId(), w.getId(), new BigDecimal(qty), "OMS", 900L, "oms").get("no");
        rsv.commit(no);
        return new Seeded(no, invId);
    }

    @Test
    void ship_generatesShipmentWithSnapshotLines_andReturnsShipmentNo() {
        Sku s = sku("SH1"); Warehouse w = wh("SH1");
        LocalDate exp = LocalDate.now().plusDays(120);
        Batch b = masterData.createBatch(s.getId(), "SHB", exp.minusDays(30), exp);
        Seeded x = seedCommitted(s, w, b, "20");

        Map<String, Object> shipped = rsv.ship(x.no());
        assertThat(shipped.get("status")).isEqualTo("SHIPPED");
        String shipNo = (String) shipped.get("shipmentNo");
        assertThat(shipNo).as("响应带出库单号").isNotNull().startsWith("SH");

        // 单头
        Map<String, Object> head = jdbc.queryForMap(
                "SELECT no, reservation_no, warehouse_id, channel, qty_total, external_no FROM shipment WHERE no=?", shipNo);
        assertThat(head.get("reservation_no")).isEqualTo(x.no());
        assertThat(head.get("channel")).isEqualTo("OMS");
        assertThat((BigDecimal) head.get("qty_total")).isEqualByComparingTo("20");
        assertThat(head.get("external_no")).as("本期 external_no 留空").isNull();

        // 行：expiry_date 快照 == 预占行快照 == 批次效期；量/台账行对齐
        Map<String, Object> line = jdbc.queryForMap(
                "SELECT sku_id, batch_id, inventory_id, expiry_date, qty, seq FROM shipment_line WHERE shipment_id=" +
                        "(SELECT id FROM shipment WHERE no=?)", shipNo);
        assertThat(((java.sql.Date) line.get("expiry_date")).toLocalDate()).isEqualTo(exp);
        assertThat((BigDecimal) line.get("qty")).isEqualByComparingTo("20");
        assertThat(line.get("batch_id")).isEqualTo(b.getId());
        assertThat(line.get("inventory_id")).isEqualTo(x.invId());

        // 唯一：一条预占行一行货
        Integer lines = jdbc.queryForObject(
                "SELECT COUNT(*) FROM shipment_line WHERE reservation_line_id=" +
                        "(SELECT id FROM reservation_line WHERE reservation_id=(SELECT id FROM reservation WHERE no=?) LIMIT 1)",
                Integer.class, x.no());
        assertThat(lines).isEqualTo(1);
    }

    @Test
    void shipTwiceWithDifferentKey_409_alreadyExists_singleShipment() {
        Sku s = sku("SH2"); Warehouse w = wh("SH2");
        Batch b = futureBatch(s.getId(), "SHB2");
        Seeded x = seedCommitted(s, w, b, "10");

        rsv.ship(x.no());
        Integer shipCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM shipment WHERE reservation_no=?", Integer.class, x.no());
        assertThat(shipCount).as("首次发货生成 1 张出库单").isEqualTo(1);

        // 直接调 service（绕开同幂等键回放）：SHIPPED 再发 → 409 SHIPMENT_ALREADY_EXISTS
        assertThatThrownBy(() -> rsv.ship(x.no()))
                .isInstanceOf(BizException.class)
                .satisfies(e -> {
                    assertThat(((BizException) e).getHttpStatus()).isEqualTo(409);
                    assertThat(((BizException) e).getCode()).isEqualTo("SHIPMENT_ALREADY_EXISTS");
                });
        Integer shipCountAfter = jdbc.queryForObject(
                "SELECT COUNT(*) FROM shipment WHERE reservation_no=?", Integer.class, x.no());
        assertThat(shipCountAfter).as("重复发货不产生第二张出库单").isEqualTo(1);
    }
}
