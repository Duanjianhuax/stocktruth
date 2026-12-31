package com.stocktruth.erp.purchase;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.common.DocNoGenerator;
import com.stocktruth.erp.masterdata.MasterDataService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 采购申请 + 采购订单。 */
@Service
@RequiredArgsConstructor
public class PurchaseService {

    private static final BigDecimal ZERO = new BigDecimal("0");

    private final PurchaseRequisitionMapper prMapper;
    private final PurchaseRequisitionLineMapper prLineMapper;
    private final PurchaseOrderMapper poMapper;
    private final PurchaseOrderLineMapper poLineMapper;
    private final DocNoGenerator docNo;
    private final MasterDataService masterData;

    // ============ 采购申请 ============

    @Transactional
    public Map<String, Object> createRequisition(String applicant, String remark, List<PrLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new BizException("INVALID_REQUEST", 400, "申请明细为空");
        }
        Set<Long> seen = new HashSet<>();
        for (PrLine l : lines) {
            if (l.skuId() == null) throw new BizException("SKU_NOT_FOUND", 404, "skuId 为空");
            if (l.qty() == null || l.qty().compareTo(ZERO) <= 0) {
                throw new BizException("QTY_NEGATIVE", 400, "申请数量必须为正");
            }
            if (!seen.add(l.skuId())) {
                throw new BizException("DUPLICATE_LINE_IN_REQUEST", 400, "同一 SKU 重复: " + l.skuId());
            }
        }
        for (PrLine l : lines) masterData.requireSku(l.skuId());

        String no = docNo.next("XQ");
        PurchaseRequisition pr = new PurchaseRequisition();
        pr.setNo(no);
        pr.setStatus("DRAFT");
        pr.setApplicant(applicant);
        pr.setRemark(remark);
        pr.setCreatedAt(LocalDateTime.now());
        prMapper.insert(pr);
        for (PrLine l : lines) {
            PurchaseRequisitionLine line = new PurchaseRequisitionLine();
            line.setRequisitionId(pr.getId());
            line.setSkuId(l.skuId());
            line.setQty(l.qty());
            prLineMapper.insert(line);
        }
        return requisitionDetail(no);
    }

    public PurchaseRequisition requirePr(String no) {
        PurchaseRequisition pr = prMapper.selectOne(new QueryWrapper<PurchaseRequisition>().eq("no", no));
        if (pr == null) throw new BizException("PR_NOT_FOUND", 404, "采购申请不存在: " + no);
        return pr;
    }

    public List<PurchaseRequisition> listRequisitions(String status) {
        QueryWrapper<PurchaseRequisition> q = new QueryWrapper<>();
        if (status != null && !status.isBlank()) q.eq("status", status);
        q.orderByDesc("id");
        return prMapper.selectList(q);
    }

    public Map<String, Object> requisitionDetail(String no) {
        PurchaseRequisition pr = requirePr(no);
        List<PurchaseRequisitionLine> lines = prLineMapper.selectList(
                new QueryWrapper<PurchaseRequisitionLine>().eq("requisition_id", pr.getId()).orderByAsc("id"));
        Map<String, Object> m = new HashMap<>();
        m.put("requisition", pr);
        m.put("lines", lines);
        return m;
    }

    @Transactional
    public Map<String, Object> submitRequisition(String no) {
        PurchaseRequisition pr = requirePr(no);
        int cas = prMapper.submitCas(no);
        if (cas != 1) {
            throw new BizException("PR_STATUS_INVALID", 409,
                    "只有 DRAFT 可提交，当前状态: " + pr.getStatus());
        }
        return requisitionDetail(no);
    }

    // ============ 采购订单 ============

    /**
     * 建订单：可直接建，也可从采购申请转来（requisitionNo 非空）。
     * 从申请单转来时申请单必须 SUBMITTED，转后 CAS 置 CONVERTED；只能转一次。
     */
    @Transactional
    public Map<String, Object> createOrder(CreateOrderCmd cmd) {
        if (cmd.lines() == null || cmd.lines().isEmpty()) {
            throw new BizException("INVALID_REQUEST", 400, "订单明细为空");
        }
        masterData.requireSupplier(cmd.supplierId());
        masterData.requireWarehouse(cmd.warehouseId());

        PurchaseRequisition pr = null;
        if (cmd.requisitionNo() != null && !cmd.requisitionNo().isBlank()) {
            pr = requirePr(cmd.requisitionNo());
            if (!"SUBMITTED".equals(pr.getStatus())) {
                throw new BizException("PR_STATUS_INVALID", 409,
                        "只有 SUBMITTED 的申请单可转订单，当前: " + pr.getStatus());
            }
        }

        Set<Long> seen = new HashSet<>();
        for (OrderLineCmd l : cmd.lines()) {
            if (l.skuId() == null) throw new BizException("SKU_NOT_FOUND", 404, "skuId 为空");
            if (l.qty() == null || l.qty().compareTo(ZERO) <= 0) {
                throw new BizException("QTY_NEGATIVE", 400, "订购数量必须为正");
            }
            if (l.unitPrice() == null || l.unitPrice().compareTo(ZERO) < 0) {
                throw new BizException("INVALID_REQUEST", 400, "单价不能为负");
            }
            if (!seen.add(l.skuId())) {
                throw new BizException("DUPLICATE_LINE_IN_REQUEST", 400, "同一订单同一 SKU 只能一行: " + l.skuId());
            }
            masterData.requireSku(l.skuId());
        }

        String no = docNo.next("CG");
        PurchaseOrder po = new PurchaseOrder();
        po.setNo(no);
        po.setSupplierId(cmd.supplierId());
        po.setWarehouseId(cmd.warehouseId());
        po.setRequisitionNo(pr != null ? pr.getNo() : null);
        po.setStatus("DRAFT");
        po.setExpectedDate(cmd.expectedDate());
        po.setCreatedAt(LocalDateTime.now());
        po.setVersion(0);

        BigDecimal total = ZERO;
        List<PurchaseOrderLine> lineEntities = new ArrayList<>();
        for (OrderLineCmd l : cmd.lines()) {
            BigDecimal amount = l.qty().multiply(l.unitPrice()).setScale(6, RoundingMode.HALF_UP);
            total = total.add(amount);
            PurchaseOrderLine e = new PurchaseOrderLine();
            e.setSkuId(l.skuId());
            e.setQty(l.qty());
            e.setUnitPrice(l.unitPrice());
            e.setAmount(amount);
            e.setReceivedQty(ZERO);
            lineEntities.add(e);
        }
        po.setTotalAmount(total.setScale(6, RoundingMode.HALF_UP));
        poMapper.insert(po);
        for (PurchaseOrderLine e : lineEntities) {
            e.setOrderId(po.getId());
            poLineMapper.insert(e);
        }

        if (pr != null) {
            int cas = prMapper.convertCas(pr.getNo());
            if (cas != 1) {
                throw new BizException("PR_STATUS_INVALID", 409, "申请单已被转单: " + pr.getNo());
            }
        }
        return orderDetail(no);
    }

    public PurchaseOrder requirePo(String no) {
        PurchaseOrder po = poMapper.selectOne(new QueryWrapper<PurchaseOrder>().eq("no", no));
        if (po == null) throw new BizException("PO_NOT_FOUND", 404, "采购订单不存在: " + no);
        return po;
    }

    public List<Map<String, Object>> listOrders(String status, Long supplierId) {
        QueryWrapper<PurchaseOrder> q = new QueryWrapper<>();
        if (status != null && !status.isBlank()) q.eq("status", status);
        if (supplierId != null) q.eq("supplier_id", supplierId);
        q.orderByDesc("id");
        List<PurchaseOrder> orders = poMapper.selectList(q);
        List<Map<String, Object>> out = new ArrayList<>();
        for (PurchaseOrder po : orders) {
            Map<String, Object> m = orderToMap(po);
            m.put("inTransitQty", inTransitOfOrder(po.getId()));
            out.add(m);
        }
        return out;
    }

    public Map<String, Object> orderDetail(String no) {
        PurchaseOrder po = requirePo(no);
        List<PurchaseOrderLine> lines = poLineMapper.selectList(
                new QueryWrapper<PurchaseOrderLine>().eq("order_id", po.getId()).orderByAsc("id"));
        List<Map<String, Object>> enriched = new ArrayList<>();
        for (PurchaseOrderLine l : lines) {
            Map<String, Object> lm = new LinkedHashMap<>();
            lm.put("id", l.getId());
            lm.put("skuId", l.getSkuId());
            lm.put("qty", l.getQty());
            lm.put("unitPrice", l.getUnitPrice());
            lm.put("amount", l.getAmount());
            lm.put("receivedQty", l.getReceivedQty());
            lm.put("inTransitQty", l.getQty().subtract(l.getReceivedQty()));
            enriched.add(lm);
        }
        Map<String, Object> m = orderToMap(po);
        m.put("lines", enriched);
        m.put("inTransitQty", inTransitOfOrder(po.getId()));
        return m;
    }

    private Map<String, Object> orderToMap(PurchaseOrder po) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("purchaseOrder", po);
        return m;
    }

    /** 在途量（唯一口径）：Σ(qty − received_qty)，仅限 CONFIRMED / PARTIAL_RECEIVED 的订单。 */
    public BigDecimal inTransitOfOrder(Long orderId) {
        PurchaseOrder po = poMapper.selectById(orderId);
        if (po == null) return ZERO;
        if (!"CONFIRMED".equals(po.getStatus()) && !"PARTIAL_RECEIVED".equals(po.getStatus())) {
            return ZERO;
        }
        List<PurchaseOrderLine> lines = poLineMapper.selectList(
                new QueryWrapper<PurchaseOrderLine>().eq("order_id", orderId));
        BigDecimal sum = ZERO;
        for (PurchaseOrderLine l : lines) sum = sum.add(l.getQty().subtract(l.getReceivedQty()));
        return sum;
    }

    @Transactional
    public Map<String, Object> confirmOrder(String no) {
        PurchaseOrder po = requirePo(no);
        if (!"DRAFT".equals(po.getStatus())) {
            throw new BizException("PO_ALREADY_CONFIRMED", 409, "订单已确认或已作废: " + no);
        }
        List<PurchaseOrderLine> lines = poLineMapper.selectList(
                new QueryWrapper<PurchaseOrderLine>().eq("order_id", po.getId()));
        BigDecimal total = ZERO;
        for (PurchaseOrderLine l : lines) {
            BigDecimal amount = l.getQty().multiply(l.getUnitPrice()).setScale(6, RoundingMode.HALF_UP);
            total = total.add(amount);
        }
        total = total.setScale(6, RoundingMode.HALF_UP);
        int cas = poMapper.confirmCas(no, po.getVersion(), total, LocalDateTime.now());
        if (cas != 1) {
            throw new BizException("PO_ALREADY_CONFIRMED", 409, "订单已被确认: " + no);
        }
        return orderDetail(no);
    }

    @Transactional
    public Map<String, Object> cancelOrder(String no) {
        PurchaseOrder po = requirePo(no);
        int cas = poMapper.cancelCas(no);
        if (cas != 1) {
            throw new BizException("PO_STATUS_INVALID", 409, "只有 DRAFT 可取消，当前状态: " + po.getStatus());
        }
        return orderDetail(no);
    }

    // ---- 化学结构（供 ReceiptService 复用）----
    public List<PurchaseOrderLine> linesOf(Long orderId) {
        return poLineMapper.selectList(new QueryWrapper<PurchaseOrderLine>().eq("order_id", orderId));
    }

    public record PrLine(Long skuId, BigDecimal qty) {}
    public record OrderLineCmd(Long skuId, BigDecimal qty, BigDecimal unitPrice) {}
    public record CreateOrderCmd(Long supplierId, Long warehouseId, String requisitionNo,
                                 java.time.LocalDate expectedDate, List<OrderLineCmd> lines) {}
}
