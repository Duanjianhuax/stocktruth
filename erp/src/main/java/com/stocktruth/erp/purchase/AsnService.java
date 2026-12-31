package com.stocktruth.erp.purchase;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.common.DocNoGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 到货通知（ASN）。单号 DH。 */
@Service
@RequiredArgsConstructor
public class AsnService {

    private static final BigDecimal ZERO = new BigDecimal("0");

    private final AsnMapper asnMapper;
    private final AsnLineMapper asnLineMapper;
    private final PurchaseOrderMapper poMapper;
    private final PurchaseOrderLineMapper poLineMapper;
    private final PurchaseService purchaseService;
    private final DocNoGenerator docNo;

    @Transactional
    public Map<String, Object> create(String orderNo, LocalDate expectedArrival, List<AsnLineCmd> lines) {
        PurchaseOrder po = purchaseService.requirePo(orderNo);
        if (!"CONFIRMED".equals(po.getStatus()) && !"PARTIAL_RECEIVED".equals(po.getStatus())) {
            throw new BizException("PO_STATUS_INVALID", 409,
                    "只有 CONFIRMED / PARTIAL_RECEIVED 的订单可建到货通知，当前: " + po.getStatus());
        }
        if (lines == null || lines.isEmpty()) {
            throw new BizException("INVALID_REQUEST", 400, "到货明细为空");
        }
        Map<Long, PurchaseOrderLine> orderLines = new HashMap<>();
        for (PurchaseOrderLine l : purchaseService.linesOf(po.getId())) orderLines.put(l.getId(), l);

        Set<Long> seen = new HashSet<>();
        for (AsnLineCmd l : lines) {
            if (l.orderLineId() == null || !orderLines.containsKey(l.orderLineId())) {
                throw new BizException("LINE_NOT_IN_ORDER", 400, "明细不属于该订单: " + l.orderLineId());
            }
            if (l.qty() == null || l.qty().compareTo(ZERO) <= 0) {
                throw new BizException("QTY_NEGATIVE", 400, "到货数量必须为正");
            }
            if (!seen.add(l.orderLineId())) {
                throw new BizException("DUPLICATE_LINE_IN_REQUEST", 400, "到货明细重复: " + l.orderLineId());
            }
        }

        String no = docNo.next("DH");
        Asn asn = new Asn();
        asn.setNo(no);
        asn.setOrderId(po.getId());
        asn.setStatus("CREATED");
        asn.setExpectedArrival(expectedArrival);
        asn.setCreatedAt(LocalDateTime.now());
        asnMapper.insert(asn);
        for (AsnLineCmd l : lines) {
            AsnLine e = new AsnLine();
            e.setAsnId(asn.getId());
            e.setOrderLineId(l.orderLineId());
            e.setQty(l.qty());
            asnLineMapper.insert(e);
        }
        return detail(no);
    }

    public Asn requireAsn(String no) {
        Asn asn = asnMapper.selectOne(new QueryWrapper<Asn>().eq("no", no));
        if (asn == null) throw new BizException("ASN_NOT_FOUND", 404, "到货通知不存在: " + no);
        return asn;
    }

    public List<Asn> list(String orderNo) {
        QueryWrapper<Asn> q = new QueryWrapper<>();
        if (orderNo != null && !orderNo.isBlank()) {
            PurchaseOrder po = purchaseService.requirePo(orderNo);
            q.eq("order_id", po.getId());
        }
        q.orderByDesc("id");
        return asnMapper.selectList(q);
    }

    public Map<String, Object> detail(String no) {
        Asn asn = requireAsn(no);
        List<AsnLine> lines = asnLineMapper.selectList(
                new QueryWrapper<AsnLine>().eq("asn_id", asn.getId()).orderByAsc("id"));
        Map<String, Object> m = new HashMap<>();
        m.put("asn", asn);
        m.put("lines", lines);
        return m;
    }

    @Transactional
    public Map<String, Object> cancel(String no) {
        Asn asn = requireAsn(no);
        int cas = asnMapper.markCancelled(asn.getId());
        if (cas != 1) {
            throw new BizException("ASN_STATUS_INVALID", 409, "只有 CREATED 的到货通知可取消，当前: " + asn.getStatus());
        }
        return detail(no);
    }

    public List<AsnLine> linesOf(Long asnId) {
        return asnLineMapper.selectList(new QueryWrapper<AsnLine>().eq("asn_id", asnId).orderByAsc("id"));
    }

    /** 由收货事务调用：ASN CREATED → RECEIVED。 */
    public void markReceived(Long asnId) {
        asnMapper.markReceived(asnId);
    }

    public record AsnLineCmd(Long orderLineId, BigDecimal qty) {}
}
