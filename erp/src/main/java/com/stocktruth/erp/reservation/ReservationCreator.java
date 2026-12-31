package com.stocktruth.erp.reservation;

import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.common.DocNoGenerator;
import com.stocktruth.erp.inventory.FefoCandidate;
import com.stocktruth.erp.inventory.Inventory;
import com.stocktruth.erp.inventory.InventoryMapper;
import com.stocktruth.erp.inventory.InventoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 建预占的事务内核：整个 FEFO 选批 + 逐批有序加锁 + 落行必须同处一个事务，
 * 这样凑不够整单时回滚能连带撤掉已加的锁与流水（全有或全无）。
 * 单独成 bean 是为了让 ReservationService 能在事务外捕获死锁并整单重跑一次（见 §4.3）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReservationCreator {

    private static final BigDecimal ZERO = new BigDecimal("0");
    private static final int MAX_VERSION_RETRY = 3;

    private final ReservationMapper reservationMapper;
    private final ReservationLineMapper lineMapper;
    private final InventoryMapper inventoryMapper;
    private final InventoryService inventoryService;
    private final DocNoGenerator docNo;

    /** @return 新建预占单号 */
    @Transactional
    public String createTx(Long skuId, Long warehouseId, BigDecimal qty, String channel,
                           long ttlSeconds, String operator) {
        LocalDate today = LocalDate.now();
        List<FefoCandidate> candidates = inventoryMapper.fefoCandidates(skuId, warehouseId, today);
        BigDecimal totalAvail = ZERO;
        for (FefoCandidate c : candidates) totalAvail = totalAvail.add(c.getAvail());
        if (totalAvail.compareTo(qty) < 0) {
            throw new BizException("INSUFFICIENT_AVAILABLE", 409,
                    "可用量不足: need=" + qty + " available=" + totalAvail);
        }

        LocalDateTime now = LocalDateTime.now();
        String no = docNo.next("RSV");
        Reservation r = new Reservation();
        r.setNo(no);
        r.setSkuId(skuId);
        r.setWarehouseId(warehouseId);
        r.setQty(qty);
        r.setStatus("CREATED");
        r.setChannel(channel);
        r.setExpiresAt(now.plusSeconds(ttlSeconds));
        r.setCreatedBy(operator);
        r.setCreatedAt(now);
        r.setVersion(0);
        reservationMapper.insert(r);

        BigDecimal need = qty;
        int seq = 1;
        for (FefoCandidate c : candidates) {
            if (need.signum() <= 0) break;
            BigDecimal take = need.min(c.getAvail());
            if (take.signum() <= 0) continue;
            Inventory locked = lockOne(c, take);
            if (locked == null) continue;

            var led = inventoryService.writeLedger(locked, ZERO, take,
                    locked.getQtyOnHand(), "RSV_LOCK", no, operator, "CREATED", now);

            ReservationLine line = new ReservationLine();
            line.setReservationId(r.getId());
            line.setInventoryId(locked.getId());
            line.setBatchId(locked.getBatchId());
            line.setExpiryDate(c.getExpiryDate());
            line.setQty(take);
            line.setSeq(seq++);
            line.setLockLedgerId(led.getId());
            lineMapper.insert(line);

            need = need.subtract(take);
        }
        if (need.signum() > 0) {
            throw new BizException("INSUFFICIENT_AVAILABLE", 409,
                    "可用量不足（并发争用后）: need=" + need + "（整单回滚，不留锁）");
        }
        return no;
    }

    /** 对单批次原子加锁；返回加锁后的台账行，失败返回 null（换下一批/耗尽）。 */
    private Inventory lockOne(FefoCandidate c, BigDecimal take) {
        Integer ver = c.getVersion();
        for (int attempt = 0; attempt < MAX_VERSION_RETRY; attempt++) {
            if (inventoryMapper.lockQty(c.getInventoryId(), take, ver) == 1) {
                return inventoryMapper.selectById(c.getInventoryId());
            }
            Inventory fresh = inventoryMapper.selectById(c.getInventoryId());
            if (fresh == null) return null;
            BigDecimal freshAvail = fresh.getQtyOnHand().subtract(fresh.getQtyLocked());
            if (freshAvail.compareTo(take) < 0) return null;  // 该批真不够，换下一批
            ver = fresh.getVersion();
        }
        log.warn("lock version retry exhausted inventoryId={} take={}", c.getInventoryId(), take);
        return null;
    }
}
