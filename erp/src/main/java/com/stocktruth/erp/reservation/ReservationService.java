package com.stocktruth.erp.reservation;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.inventory.FefoCandidate;
import com.stocktruth.erp.inventory.Inventory;
import com.stocktruth.erp.inventory.InventoryMapper;
import com.stocktruth.erp.inventory.InventoryService;
import com.stocktruth.erp.masterdata.SkuMapper;
import com.stocktruth.erp.masterdata.WarehouseMapper;
import com.stocktruth.erp.shipment.ShipmentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 预占引擎：FEFO 有序加锁 + 全有或全无 + TTL 懒过期/清扫。
 *
 * 不超卖的唯一保证是 InventoryMapper.lockQty 里 WHERE 的 qty_on_hand - qty_locked >= delta；
 * 版本重试用新 version 重试同一行（≤3）；一批真不够（可用 < 本次应锁量）则换 FEFO 下一批；
 * 全部批次遍历完仍凑不够整单量 → INSUFFICIENT_AVAILABLE，事务回滚，一行锁都不留。
 * 建单事务内核在 ReservationCreator（逐批有序加锁），外层在此捕获死锁整单重试一次。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReservationService {

    private static final BigDecimal ZERO = new BigDecimal("0");
    private static final long MAX_TTL_SECONDS = 86400;
    /** channel 白名单（P4 起作为跨系统身份标识）：OMS/ MANUAL/ DEMO/ STRESS，未知值 400。 */
    private static final java.util.Set<String> CHANNELS =
            java.util.Set.of("OMS", "MANUAL", "DEMO", "STRESS");

    private final ReservationMapper reservationMapper;
    private final ReservationLineMapper lineMapper;
    private final ReservationCreator creator;
    private final InventoryMapper inventoryMapper;
    private final InventoryService inventoryService;
    private final SkuMapper skuMapper;
    private final WarehouseMapper warehouseMapper;
    private final ShipmentService shipmentService;

    @Value("${app.reservation.ttl-seconds:900}")
    private long defaultTtlSeconds;

    // ---------------- 建预占 ----------------

    public Map<String, Object> create(Long skuId, Long warehouseId, BigDecimal qty,
                                      String channel, Long ttlSeconds, String operator) {
        if (skuId == null || skuMapper.selectById(skuId) == null) {
            throw new BizException("SKU_NOT_FOUND", 400, "SKU 不存在: " + skuId);
        }
        if (warehouseId == null || warehouseMapper.selectById(warehouseId) == null) {
            throw new BizException("WAREHOUSE_NOT_FOUND", 400, "仓库不存在: " + warehouseId);
        }
        if (qty == null || qty.compareTo(ZERO) <= 0) {
            throw new BizException("QTY_NEGATIVE", 400, "预占数量必须为正: " + qty);
        }
        if (channel != null && !CHANNELS.contains(channel)) {
            throw new BizException("INVALID_REQUEST", 400,
                    "channel 非法（仅 OMS/MANUAL/DEMO/STRESS）: " + channel);
        }
        long ttl = ttlSeconds == null ? defaultTtlSeconds : ttlSeconds;
        if (ttl <= 0 || ttl > MAX_TTL_SECONDS) {
            throw new BizException("INVALID_REQUEST", 400, "ttlSeconds 须在 (0," + MAX_TTL_SECONDS + "]: " + ttl);
        }

        String no;
        try {
            no = creator.createTx(skuId, warehouseId, qty, channel, ttl, operator);
        } catch (DeadlockLoserDataAccessException deadlock) {
            // 有序加锁下极少触发；整单重试一次（事务已回滚，重跑 FEFO）
            log.warn("reservation deadlock, retry once sku={} wh={} qty={}", skuId, warehouseId, qty);
            try {
                no = creator.createTx(skuId, warehouseId, qty, channel, ttl, operator);
            } catch (DeadlockLoserDataAccessException again) {
                throw new BizException("LOCK_CONFLICT_RETRY_EXHAUSTED", 500, "死锁重试一次后仍失败");
            }
        }
        return detail(no);
    }

    // ---------------- 查询 ----------------

    /** 查单；进入即懒过期判定（CREATED 且 expires_at <= now → 就地置 EXPIRED 并解锁）。会写库。 */
    @Transactional
    public Map<String, Object> get(String no) {
        Reservation r = require(no);
        lazyExpire(r);
        return detail(no);
    }

    /** 列表：默认不触发过期写（避免列表页写放大），只返回当前状态。 */
    public List<Reservation> list(String status, Long skuId, Long warehouseId) {
        QueryWrapper<Reservation> q = new QueryWrapper<>();
        if (status != null && !status.isBlank()) q.eq("status", status);
        if (skuId != null) q.eq("sku_id", skuId);
        if (warehouseId != null) q.eq("warehouse_id", warehouseId);
        q.orderByDesc("created_at").orderByDesc("id");
        return reservationMapper.selectList(q);
    }

    public Map<String, Object> detail(String no) {
        Reservation r = require(no);
        List<ReservationLine> lines = lineMapper.byReservation(r.getId());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("no", r.getNo());
        m.put("skuId", r.getSkuId());
        m.put("warehouseId", r.getWarehouseId());
        m.put("qty", r.getQty());
        m.put("status", r.getStatus());
        m.put("channel", r.getChannel());
        m.put("expiresAt", r.getExpiresAt());
        m.put("releaseReason", r.getReleaseReason());
        m.put("createdAt", r.getCreatedAt());
        m.put("committedAt", r.getCommittedAt());
        m.put("releasedAt", r.getReleasedAt());
        m.put("shippedAt", r.getShippedAt());
        List<Map<String, Object>> ls = new ArrayList<>();
        List<Long> lockLedgerIds = new ArrayList<>();
        for (ReservationLine l : lines) {
            Map<String, Object> lm = new LinkedHashMap<>();
            lm.put("seq", l.getSeq());
            lm.put("batchId", l.getBatchId());
            lm.put("expiryDate", l.getExpiryDate());
            lm.put("qty", l.getQty());
            lm.put("inventoryId", l.getInventoryId());
            lm.put("lockLedgerId", l.getLockLedgerId());
            ls.add(lm);
            if (l.getLockLedgerId() != null) lockLedgerIds.add(l.getLockLedgerId());
        }
        m.put("lines", ls);
        m.put("lockLedgerIds", lockLedgerIds);
        return m;
    }

    // ---------------- 状态迁移 ----------------

    @Transactional
    public Map<String, Object> commit(String no) {
        Reservation r = require(no);
        // 懒过期双保险：只有清扫时"刚过期还没被扫到"的单会在这里被拦
        lazyExpire(r);
        if (reservationMapper.commitCas(r.getId(), LocalDateTime.now()) != 1) {
            throw new BizException("RESERVATION_STATUS_INVALID", 409,
                    "非法 commit：当前状态 " + currentStatus(r.getId()));
        }
        return detail(no);
    }

    @Transactional
    public Map<String, Object> release(String no) {
        Reservation r = require(no);
        LocalDateTime now = LocalDateTime.now();
        int upd = reservationMapper.releaseCas(r.getId(), "MANUAL", now);
        if (upd == 1) {
            unlockAll(r, "RSV_RELEASE", "CREATED/COMMITTED→RELEASED", now);
            return detail(no);
        }
        // 抢不到：RELEASED/EXPIRED 回放（这两态本来没锁，重放等价）；SHIPPED → 409（无逆向红冲）
        String st = currentStatus(r.getId());
        if ("RELEASED".equals(st) || "EXPIRED".equals(st)) {
            return detail(no);
        }
        throw new BizException("RESERVATION_STATUS_INVALID", 409, "非法释放：当前状态 " + st);
    }

    @Transactional
    public Map<String, Object> ship(String no) {
        Reservation r = require(no);
        List<ReservationLine> lines = lineMapper.byReservation(r.getId());
        for (ReservationLine l : lines) {
            Inventory inv = inventoryMapper.selectById(l.getInventoryId());
            if (inv == null || inv.getQtyOnHand().compareTo(l.getQty()) < 0) {
                throw new BizException("SHIP_QTY_SHORT", 409,
                        "实物不足以发货: inventoryId=" + l.getInventoryId());
            }
        }
        LocalDateTime now = LocalDateTime.now();
        if (reservationMapper.shipCas(r.getId(), now) != 1) {
            String st = currentStatus(r.getId());
            if ("SHIPPED".equals(st)) {
                // 已发货：一张预占只允许一张出库单（uk_ship_rsv 兜底，未及入库即转译）。
                // 同幂等键的重放由 IdempotencyService 在进服务前回放 200，走不到这里；
                // 走到这里 = 换幂等键对同一预占再发一次货 → 409。
                throw new BizException("SHIPMENT_ALREADY_EXISTS", 409, "该预占已出库: " + no);
            }
            throw new BizException("RESERVATION_STATUS_INVALID", 409, "非法发货：当前状态 " + st);
        }
        for (ReservationLine l : lines) {
            shipOne(r, l, now);
        }
        // 出库单据化：把这次发货固化成可查的出库单（唯一键兜底重复发货）
        var shipment = shipmentService.createForReservation(r, lines, now);
        Map<String, Object> d = detail(no);
        d.put("shipmentNo", shipment.getNo());
        return d;
    }

    // ---------------- 过期 ----------------

    private void lazyExpire(Reservation r) {
        if (!"CREATED".equals(r.getStatus())) return;
        if (r.getExpiresAt().isAfter(LocalDateTime.now())) return;
        LocalDateTime now = LocalDateTime.now();
        if (reservationMapper.expireCas(r.getId(), now) == 1) {
            unlockAll(r, "RSV_EXPIRE", "CREATED→EXPIRED(TTL)", now);
        }
    }

    /** 清扫任务调用：对一批到期 CREATED 做 CAS 过期；返回成功置过期的单数。 */
    @Transactional
    public int expireDue(LocalDateTime now, int limit) {
        List<Reservation> due = reservationMapper.dueForExpiry(now, limit);
        int n = 0;
        for (Reservation r : due) {
            if (reservationMapper.expireCas(r.getId(), now) == 1) {
                unlockAll(r, "RSV_EXPIRE", "CREATED→EXPIRED(TTL)", now);
                n++;
            }
        }
        return n;
    }

    // ---------------- 报表：FEFO 预演 ----------------

    public Map<String, Object> fefoPlan(Long skuId, Long warehouseId, BigDecimal qty) {
        if (skuId == null || warehouseId == null || qty == null || qty.compareTo(ZERO) <= 0) {
            throw new BizException("INVALID_REQUEST", 400, "skuId/warehouseId/qty 必填且 qty>0");
        }
        LocalDate today = LocalDate.now();
        List<FefoCandidate> candidates = inventoryMapper.fefoCandidates(skuId, warehouseId, today);
        BigDecimal need = qty;
        int seq = 1;
        List<Map<String, Object>> plan = new ArrayList<>();
        for (FefoCandidate c : candidates) {
            if (need.signum() <= 0) break;
            BigDecimal take = need.min(c.getAvail());
            if (take.signum() <= 0) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("seq", seq++);
            m.put("batchId", c.getBatchId());
            m.put("batchNo", c.getBatchNo());
            m.put("expiryDate", c.getExpiryDate());
            m.put("qty", take);
            m.put("inventoryId", c.getInventoryId());
            plan.add(m);
            need = need.subtract(take);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("satisfiable", need.signum() <= 0);
        root.put("qty", qty);
        root.put("lines", plan);
        root.put("shortage", need.max(ZERO));
        root.put("expiredAvailableQty", inventoryService.expiredAvailableQty(skuId));
        return root;
    }

    // ---------------- 内部 ----------------

    private void unlockAll(Reservation r, String bizType, String remark, LocalDateTime now) {
        List<ReservationLine> lines = lineMapper.byReservation(r.getId());
        for (ReservationLine l : lines) {
            Inventory inv = inventoryMapper.selectById(l.getInventoryId());
            if (inv == null) continue;
            if (inventoryMapper.unlockQty(inv.getId(), l.getQty(), inv.getVersion()) != 1) {
                throw new BizException("LOCK_LEDGER_INCONSISTENT", 500,
                        "解锁失败（qty_locked < delta 或版本冲突）: inventoryId=" + inv.getId()
                                + " delta=" + l.getQty());
            }
            inventoryService.writeLedger(inv, ZERO, l.getQty().negate(), inv.getQtyOnHand(),
                    bizType, r.getNo(), "system", remark, now);
        }
    }

    private void shipOne(Reservation r, ReservationLine l, LocalDateTime now) {
        Inventory inv = inventoryMapper.selectById(l.getInventoryId());
        if (inv == null) {
            throw new BizException("LOCK_LEDGER_INCONSISTENT", 500, "发货时台账行缺失: " + l.getInventoryId());
        }
        int v1 = inv.getVersion();
        if (inventoryMapper.unlockQty(inv.getId(), l.getQty(), v1) != 1) {
            throw new BizException("LOCK_LEDGER_INCONSISTENT", 500,
                    "发货解锁失败: inventoryId=" + inv.getId());
        }
        BigDecimal newQty = inv.getQtyOnHand().subtract(l.getQty());
        int upd = inventoryMapper.updateQtyAndCost(inv.getId(), newQty, inv.getUnitCost(), v1 + 1);
        if (upd != 1) {
            throw new BizException("INVALID_REQUEST", 409, "发货扣减并发冲突，请重试");
        }
        inventoryService.writeLedger(inv, l.getQty().negate(), l.getQty().negate(), newQty,
                "SHIP_OUT", r.getNo(), "system", "COMMITTED→SHIPPED", now);
    }

    private Reservation require(String no) {
        Reservation r = reservationMapper.selectOne(new QueryWrapper<Reservation>().eq("no", no));
        if (r == null) throw new BizException("RESERVATION_NOT_FOUND", 404, "预占单不存在: " + no);
        return r;
    }

    private String currentStatus(Long id) {
        Reservation r = reservationMapper.selectById(id);
        return r == null ? "UNKNOWN" : r.getStatus();
    }
}
