package com.stocktruth.oms.order;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.stocktruth.oms.common.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 状态落库（每个方法一个短事务，独立于任何 ERP 调用）。
 *
 * 迁移只允许 §4.6 的 8 条：各方法用「WHERE status=期望值」的 CAS，影响 0 行即视为非法迁移 →
 * 409 OMS_STATUS_INVALID。这样非法迁移由 SQL 的 WHERE 兜底，不靠应用层 if 兜一半。
 *
 * 之所以拆成独立 bean（而非与 ERP 调用同处一个 @Transactional）：§4.5 要求先落库提交、再在事务外
 * 调 ERP，避免「ERP 已建预占、OMS 落库失败」的孤儿锁。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderStateTx {

    private final SalesOrderMapper orderMapper;

    /** DRAFT → SUBMITTED。 */
    @Transactional
    public void markSubmitted(String no) {
        cas(no, "DRAFT", "SUBMITTED");
    }

    /** SUBMITTED → ALLOCATED（预占成功回写单号）。 */
    @Transactional
    public void reserveOk(String no, String reservationNo) {
        UpdateWrapper<SalesOrder> u = new UpdateWrapper<>();
        u.eq("no", no).eq("status", "SUBMITTED")
                .set("status", "ALLOCATED").set("erp_reservation_no", reservationNo)
                .set("last_error_code", null).set("last_error_msg", null)
                .set("updated_at", LocalDateTime.now()).setSql("version = version + 1");
        if (orderMapper.update(null, u) != 1) throw invalid(no, "ALLOCATED");
    }

    /** AWAITING_STOCK / HANDOFF_FAILED → ALLOCATED（重放且预占成功）。 */
    @Transactional
    public void retryReserveOk(String no, String reservationNo) {
        UpdateWrapper<SalesOrder> u = new UpdateWrapper<>();
        u.eq("no", no).in("status", "AWAITING_STOCK", "HANDOFF_FAILED")
                .set("status", "ALLOCATED").set("erp_reservation_no", reservationNo)
                .set("last_error_code", null).set("last_error_msg", null)
                .set("updated_at", LocalDateTime.now()).setSql("version = version + 1");
        if (orderMapper.update(null, u) != 1) throw invalid(no, "ALLOCATED");
    }

    /** SUBMITTED → AWAITING_STOCK（预占 409 回写）。 */
    @Transactional
    public void reserveRejected(String no, String erpCode, String erpMsg) {
        UpdateWrapper<SalesOrder> u = new UpdateWrapper<>();
        u.eq("no", no).eq("status", "SUBMITTED")
                .set("status", "AWAITING_STOCK").set("last_error_code", erpCode).set("last_error_msg", trunc(erpMsg))
                .set("updated_at", LocalDateTime.now()).setSql("version = version + 1");
        if (orderMapper.update(null, u) != 1) throw invalid(no, "AWAITING_STOCK");
    }

    /** 不可达：订单保持当前状态（SUBMITTED/AWAITING_STOCK），仅记 HANDOFF_UNREACHABLE，可重放。 */
    @Transactional
    public void markUnreachable(String no, String fromStatus) {
        UpdateWrapper<SalesOrder> u = new UpdateWrapper<>();
        u.eq("no", no).eq("status", fromStatus)
                .set("last_error_code", "HANDOFF_UNREACHABLE").set("last_error_msg", "ERP 不可达/超时")
                .set("updated_at", LocalDateTime.now()).setSql("version = version + 1");
        if (orderMapper.update(null, u) != 1) throw invalid(no, fromStatus);
    }

    /** SUBMITTED → HANDOFF_FAILED（重放耗尽）。 */
    @Transactional
    public void handoffFailed(String no) {
        UpdateWrapper<SalesOrder> u = new UpdateWrapper<>();
        u.eq("no", no).eq("status", "SUBMITTED")
                .set("status", "HANDOFF_FAILED").set("updated_at", LocalDateTime.now()).setSql("version = version + 1");
        if (orderMapper.update(null, u) != 1) throw invalid(no, "HANDOFF_FAILED");
    }

    /** 仅记错误，不动状态（如 commit/ship 阶段的拒绝）。 */
    @Transactional
    public void markError(String no, String code, String msg) {
        UpdateWrapper<SalesOrder> u = new UpdateWrapper<>();
        u.eq("no", no)
                .set("last_error_code", code).set("last_error_msg", trunc(msg))
                .set("updated_at", LocalDateTime.now()).setSql("version = version + 1");
        orderMapper.update(null, u);
    }

    /** ALLOCATED → SHIPPED（ERP shipped 成功回写出库单号）。 */
    @Transactional
    public void shipOk(String no, String shipmentNo) {
        UpdateWrapper<SalesOrder> u = new UpdateWrapper<>();
        u.eq("no", no).eq("status", "ALLOCATED")
                .set("status", "SHIPPED").set("erp_shipment_no", shipmentNo)
                .set("last_error_code", null).set("last_error_msg", null)
                .set("updated_at", LocalDateTime.now()).setSql("version = version + 1");
        if (orderMapper.update(null, u) != 1) throw invalid(no, "SHIPPED");
    }

    /** SHIPPED → CLOSED（人工归档）。 */
    @Transactional
    public void close(String no) {
        UpdateWrapper<SalesOrder> u = new UpdateWrapper<>();
        u.eq("no", no).eq("status", "SHIPPED")
                .set("status", "CLOSED").set("updated_at", LocalDateTime.now()).setSql("version = version + 1");
        if (orderMapper.update(null, u) != 1) throw invalid(no, "CLOSED");
    }

    /** DRAFT/SUBMITTED/AWAITING_STOCK → CANCELLED。 */
    @Transactional
    public void cancel(String no) {
        UpdateWrapper<SalesOrder> u = new UpdateWrapper<>();
        u.eq("no", no).in("status", "DRAFT", "SUBMITTED", "AWAITING_STOCK")
                .set("status", "CANCELLED").set("updated_at", LocalDateTime.now()).setSql("version = version + 1");
        if (orderMapper.update(null, u) != 1) throw invalid(no, "CANCELLED");
    }

    private void cas(String no, String from, String to) {
        UpdateWrapper<SalesOrder> u = new UpdateWrapper<>();
        u.eq("no", no).eq("status", from).set("status", to)
                .set("updated_at", LocalDateTime.now()).setSql("version = version + 1");
        if (orderMapper.update(null, u) != 1) throw invalid(no, to);
    }

    private BizException invalid(String no, String to) {
        return new BizException("OMS_STATUS_INVALID", 409, "非法迁移到 " + to + ": " + no);
    }

    private String trunc(String s) {
        if (s == null) return null;
        return s.length() <= 512 ? s : s.substring(0, 512);
    }
}
