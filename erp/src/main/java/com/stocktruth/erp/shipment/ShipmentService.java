package com.stocktruth.erp.shipment;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.common.DocNoGenerator;
import com.stocktruth.erp.reservation.Reservation;
import com.stocktruth.erp.reservation.ReservationLine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 出库单据化：把「发货已扣账」这一事实固化成可查的出库单。
 *
 * 一张预占单只允许出一张出库单（uk_ship_rsv），一条预占行只允许出一行货（uk_shipl_resline）——
 * 重复发货由数据库唯一键兜底，而不是应用层 if(存在) return；命中唯一键转译成 SHIPMENT_ALREADY_EXISTS。
 * shipment_line.expiry_date 从 reservation_line 快照照抄，不 join batch 现算（与 P3 同口径）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShipmentService {

    private static final BigDecimal ZERO = new BigDecimal("0");

    private final ShipmentMapper shipmentMapper;
    private final ShipmentLineMapper lineMapper;
    private final DocNoGenerator docNo;

    /** 在 ship() 的同一事务内生成出库单头与行。命中唯一键 → SHIPMENT_ALREADY_EXISTS。 */
    public Shipment createForReservation(Reservation r, List<ReservationLine> lines, LocalDateTime shippedAt) {
        LocalDateTime now = LocalDateTime.now();
        BigDecimal qtyTotal = ZERO;
        for (ReservationLine l : lines) qtyTotal = qtyTotal.add(l.getQty());

        Shipment s = new Shipment();
        s.setNo(docNo.next("SH"));
        s.setReservationNo(r.getNo());
        s.setWarehouseId(r.getWarehouseId());
        s.setChannel(r.getChannel() == null || r.getChannel().isBlank() ? "MANUAL" : r.getChannel());
        s.setExternalNo(null);
        s.setQtyTotal(qtyTotal);
        s.setShippedAt(shippedAt);
        s.setCreatedAt(now);
        try {
            shipmentMapper.insert(s);
        } catch (DuplicateKeyException dup) {
            throw new BizException("SHIPMENT_ALREADY_EXISTS", 409, "该预占已出库: " + r.getNo());
        }

        for (ReservationLine l : lines) {
            ShipmentLine sl = new ShipmentLine();
            sl.setShipmentId(s.getId());
            sl.setReservationLineId(l.getId());
            sl.setSkuId(r.getSkuId());
            sl.setBatchId(l.getBatchId());
            sl.setInventoryId(l.getInventoryId());
            sl.setExpiryDate(l.getExpiryDate());
            sl.setQty(l.getQty());
            sl.setSeq(l.getSeq());
            try {
                lineMapper.insert(sl);
            } catch (DuplicateKeyException dup) {
                throw new BizException("SHIPMENT_ALREADY_EXISTS", 409,
                        "预占行已出库: reservationLineId=" + l.getId());
            }
        }
        return s;
    }

    public Shipment findByReservationNo(String reservationNo) {
        return shipmentMapper.selectOne(new QueryWrapper<Shipment>().eq("reservation_no", reservationNo));
    }

    public List<Map<String, Object>> list(String from, String to, String reservationNo) {
        QueryWrapper<Shipment> q = new QueryWrapper<>();
        if (from != null && !from.isBlank()) q.ge("shipped_at", from);
        if (to != null && !to.isBlank()) q.le("shipped_at", to);
        if (reservationNo != null && !reservationNo.isBlank()) q.eq("reservation_no", reservationNo);
        q.orderByDesc("shipped_at").orderByDesc("id");
        List<Map<String, Object>> out = new ArrayList<>();
        for (Shipment s : shipmentMapper.selectList(q)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("no", s.getNo());
            m.put("reservationNo", s.getReservationNo());
            m.put("warehouseId", s.getWarehouseId());
            m.put("channel", s.getChannel());
            m.put("qtyTotal", s.getQtyTotal());
            m.put("shippedAt", s.getShippedAt());
            out.add(m);
        }
        return out;
    }

    public Map<String, Object> detail(String no) {
        Shipment s = shipmentMapper.selectOne(new QueryWrapper<Shipment>().eq("no", no));
        if (s == null) throw new BizException("SHIPMENT_NOT_FOUND", 404, "出库单不存在: " + no);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("no", s.getNo());
        m.put("reservationNo", s.getReservationNo());
        m.put("warehouseId", s.getWarehouseId());
        m.put("channel", s.getChannel());
        m.put("externalNo", s.getExternalNo());
        m.put("qtyTotal", s.getQtyTotal());
        m.put("shippedAt", s.getShippedAt());
        m.put("createdAt", s.getCreatedAt());
        List<Map<String, Object>> ls = new ArrayList<>();
        for (ShipmentLine l : lineMapper.byShipment(s.getId())) {
            Map<String, Object> lm = new LinkedHashMap<>();
            lm.put("seq", l.getSeq());
            lm.put("skuId", l.getSkuId());
            lm.put("batchId", l.getBatchId());
            lm.put("inventoryId", l.getInventoryId());
            lm.put("expiryDate", l.getExpiryDate());
            lm.put("qty", l.getQty());
            lm.put("reservationLineId", l.getReservationLineId());
            ls.add(lm);
        }
        m.put("lines", ls);
        return m;
    }
}
