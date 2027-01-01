package com.stocktruth.oms.order;

import com.stocktruth.oms.common.BizException;
import com.stocktruth.oms.integration.ErpHandoff;
import com.stocktruth.oms.integration.ErpHandoff.HandoffOutcome;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 订单动作编排：提交 / 发货 / 取消 / 重放 / 归档。
 *
 * 每个写动作：先「落库置态并提交」（OrderStateTx，独立短事务），再「事务外调 ERP」（ErpHandoff，自带留痕）。
 * submit/ship 失败即返回，不后台偷偷重发；只有人工 retry 会重放，且受 §4.8 attempt 上限约束。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderActions {

    private final OrderService orderService;
    private final OrderStateTx stateTx;
    private final ErpHandoff erp;

    // ---------------- submit：调 ERP 建预占 ----------------

    public Map<String, Object> submit(String no) {
        Map<String, Object> headline = orderService.detail(no); // 存在性校验
        // 1) 先落库（提交事务）
        stateTx.markSubmitted(no);
        // 2) 事务外调 ERP
        SalesOrderView v = loadView(no);
        Map<String, Object> body = reserveBody(v);
        HandoffOutcome o = erp.reserve(no, body);
        return applyReserveOutcome(no, o);
    }

    /** retry：仅 SUBMITTED / AWAITING_STOCK / HANDOFF_FAILED 可重放建预占（受 attempt 上限）。 */
    public Map<String, Object> retry(String no) {
        SalesOrderView v = loadView(no);
        if (!"SUBMITTED".equals(v.status) && !"AWAITING_STOCK".equals(v.status)
                && !"HANDOFF_FAILED".equals(v.status)) {
            throw new BizException("OMS_STATUS_INVALID", 409, "当前状态不可重放: " + v.status);
        }
        // 重放耗尽：SUBMITTED 的单转 HANDOFF_FAILED（§4.6 第 4 条），其余非终态保持原状态
        String idem = ErpHandoff.idemKey(no, "reserve");
        if (erp.usedAttempt("ERP_RESERVATION", idem) >= 3) {
            if ("SUBMITTED".equals(v.status)) stateTx.handoffFailed(no);
            throw new BizException("HANDOFF_LIMIT_EXCEEDED", 409, "重放耗尽（单步 attempt > 3）: " + no);
        }
        Map<String, Object> body = reserveBody(v);
        HandoffOutcome o = erp.reserve(no, body);
        return applyReserveOutcome(no, o);
    }

    private Map<String, Object> applyReserveOutcome(String no, HandoffOutcome o) {
        if (o.ok()) {
            String rsvNo = o.field("no");
            SalesOrderView v = loadView(no);
            if ("SUBMITTED".equals(v.status)) stateTx.reserveOk(no, rsvNo);
            else stateTx.retryReserveOk(no, rsvNo);
            Map<String, Object> d = orderService.detail(no);
            d.put("handoff", o.asMap());
            return d;
        }
        if (o.rejected()) {
            String erpCode = o.erpErrorCode() == null ? "HANDOFF_REJECTED" : o.erpErrorCode();
            String erpMsg = o.field("message");
            SalesOrderView v = loadView(no);
            if ("SUBMITTED".equals(v.status)) {
                stateTx.reserveRejected(no, erpCode, erpMsg);
                throw new BizException("HANDOFF_REJECTED", 409, "ERP 拒绝: " + erpCode + " " + safe(erpMsg));
            } else if ("AWAITING_STOCK".equals(v.status) || "HANDOFF_FAILED".equals(v.status)) {
                // 重放仍不够：保持同一非终态，仅记错误
                stateTx.markError(no, erpCode, erpMsg);
                throw new BizException("HANDOFF_REJECTED", 409, "ERP 拒绝: " + erpCode + " " + safe(erpMsg));
            }
            throw new BizException("OMS_STATUS_INVALID", 409, "当前状态不可处理预占结果: " + v.status);
        }
        // UNREACHABLE：订单保持当前状态，记 HANDOFF_UNREACHABLE，可重放
        SalesOrderView v = loadView(no);
        stateTx.markUnreachable(no, v.status);
        throw new BizException("HANDOFF_UNREACHABLE", 502, "ERP 不可达/超时，订单可重放: " + no);
    }

    // ---------------- ship：调 ERP commit，再调 ERP shipped ----------------

    public Map<String, Object> ship(String no) {
        SalesOrderView v = loadView(no);
        if (!"ALLOCATED".equals(v.status)) {
            throw new BizException("OMS_STATUS_INVALID", 409, "仅 ALLOCATED 可发货: " + v.status);
        }
        if (v.erpReservationNo == null) {
            throw new BizException("OMS_STATUS_INVALID", 409, "订单缺 ERP 预占号");
        }
        // ERP 的 shipped 只接受 COMMITTED：预占建出是 CREATED，故发货前必须先 commit（ERP_COMMIT）。
        // 两步都在 handoff_call 留痕；commit 的幂等键 oms:{no}:commit、ship 的 oms:{no}:ship 各自恒定。
        HandoffOutcome c = erp.commit(no, v.erpReservationNo);
        if (c.unreachable()) {
            stateTx.markError(no, "HANDOFF_UNREACHABLE", "ERP 不可达/超时（commit）");
            throw new BizException("HANDOFF_UNREACHABLE", 502, "ERP 不可达/超时，可重放");
        }
        if (!c.ok()) {
            String code = c.erpErrorCode() == null ? "HANDOFF_REJECTED" : c.erpErrorCode();
            stateTx.markError(no, code, c.field("message"));
            throw new BizException("HANDOFF_REJECTED", 409, "ERP 拒绝确认: " + code + " " + safe(c.field("message")));
        }
        HandoffOutcome o = erp.ship(no, v.erpReservationNo);
        if (o.ok()) {
            stateTx.shipOk(no, o.field("shipmentNo"));
            Map<String, Object> d = orderService.detail(no);
            d.put("handoff", o.asMap());
            return d;
        }
        if (o.unreachable()) {
            stateTx.markError(no, "HANDOFF_UNREACHABLE", "ERP 不可达/超时");
            throw new BizException("HANDOFF_UNREACHABLE", 502, "ERP 不可达/超时，可重放");
        }
        String erpCode = o.erpErrorCode() == null ? "HANDOFF_REJECTED" : o.erpErrorCode();
        stateTx.markError(no, erpCode, o.field("message"));
        throw new BizException("HANDOFF_REJECTED", 409, "ERP 拒绝发货: " + erpCode + " " + safe(o.field("message")));
    }

    // ---------------- cancel：ALLOCATED 先调 ERP 释放，再取消 ----------------

    public Map<String, Object> cancel(String no) {
        SalesOrderView v = loadView(no);
        switch (v.status) {
            case "DRAFT", "SUBMITTED", "AWAITING_STOCK" -> stateTx.cancel(no);
            case "ALLOCATED" -> {
                if (v.erpReservationNo == null) {
                    throw new BizException("OMS_STATUS_INVALID", 409, "订单缺 ERP 预占号，无法释放");
                }
                HandoffOutcome o = erp.release(no, v.erpReservationNo);
                if (o.unreachable()) {
                    stateTx.markError(no, "HANDOFF_UNREACHABLE", "ERP 不可达/超时");
                    throw new BizException("HANDOFF_UNREACHABLE", 502, "ERP 不可达，无法释放预占，可重放");
                }
                // 释放成功或有响应的可重放错误（如已 RELEASED/EXPIRED 的等价回放）都继续取消
                stateTx.cancel(no);
            }
            default -> throw new BizException("OMS_STATUS_INVALID", 409, "当前状态不可取消: " + v.status);
        }
        Map<String, Object> d = orderService.detail(no);
        d.put("status", "CANCELLED");
        return d;
    }

    // ---------------- close：SHIPPED → CLOSED（人工归档） ----------------

    public Map<String, Object> close(String no) {
        stateTx.close(no);
        Map<String, Object> d = orderService.detail(no);
        d.put("status", "CLOSED");
        return d;
    }

    // ---------------- 内部 ----------------

    private SalesOrderView loadView(String no) {
        return SalesOrderView.of(orderService.detail(no));
    }

    private Map<String, Object> reserveBody(SalesOrderView v) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("skuId", v.firstSkuId());
        body.put("warehouseId", v.warehouseId);
        body.put("qty", v.totalQty());
        body.put("channel", "OMS");
        return body;
    }

    private String safe(String s) {
        return s == null ? "" : s;
    }

    /** 订单视图的极简投影（从 detail Map 取回编排需要的字段）。 */
    static final class SalesOrderView {
        String status;
        String erpReservationNo;
        Long warehouseId;
        java.math.BigDecimal totalQty;
        private final List<Long> skuIds = new ArrayList<>();

        static SalesOrderView of(Map<String, Object> d) {
            SalesOrderView v = new SalesOrderView();
            v.status = (String) d.get("status");
            v.erpReservationNo = (String) d.get("erpReservationNo");
            v.warehouseId = d.get("warehouseId") == null ? null : ((Number) d.get("warehouseId")).longValue();
            java.math.BigDecimal qty = new java.math.BigDecimal("0");
            Object linesObj = d.get("lines");
            if (linesObj instanceof List<?> lines) {
                for (Object lo : lines) {
                    if (lo instanceof Map<?, ?> lm) {
                        Object q = lm.get("qty");
                        if (q != null) qty = qty.add(new java.math.BigDecimal(q.toString()));
                        Object sku = lm.get("skuId");
                        if (sku != null) v.skuIds.add(((Number) sku).longValue());
                    }
                }
            }
            v.totalQty = qty;
            return v;
        }

        Long firstSkuId() {
            return skuIds.isEmpty() ? null : skuIds.get(0);
        }

        java.math.BigDecimal totalQty() {
            return totalQty;
        }
    }
}
