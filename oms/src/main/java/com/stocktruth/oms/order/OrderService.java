package com.stocktruth.oms.order;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.stocktruth.oms.common.BizException;
import com.stocktruth.oms.customer.Customer;
import com.stocktruth.oms.customer.CustomerMapper;
import com.stocktruth.oms.handoff.HandoffCall;
import com.stocktruth.oms.handoff.HandoffCallMapper;
import com.stocktruth.oms.integration.ErpHandoff;
import com.stocktruth.oms.integration.ErpHandoff.HandoffOutcome;
import com.stocktruth.oms.shop.Shop;
import com.stocktruth.oms.shop.ShopMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 订单主流程 + 状态机（§4.6 八条迁移，其余 409 OMS_STATUS_INVALID）。
 *
 * 顺序铁律（§4.5）：先落库、再外调。submit 先把 SUBMITTED 提交事务，再在事务外调 ERP；
 * 一旦先调成功再落库，落库失败就会留下「ERP 有预占、OMS 没单」的孤儿锁。
 *
 * 库存：本服务不含任何库存数字，库存一律实时问 ERP（经 ErpHandoff），只存 ERP 单号引用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final BigDecimal ZERO = new BigDecimal("0");

    private final SalesOrderMapper orderMapper;
    private final SalesOrderLineMapper lineMapper;
    private final ShopMapper shopMapper;
    private final CustomerMapper customerMapper;
    private final HandoffCallMapper handoffMapper;
    private final ErpHandoff erp;

    // ---------------- 建单（DRAFT，只落 OMS 库）----------------

    @Transactional
    public Map<String, Object> createOrder(String shopCode, Long warehouseId, String customerCode,
                                           List<LineReq> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new BizException("OMS_QTY_INVALID", 400, "订单至少一行");
        }
        for (LineReq l : lines) {
            if (l.qty() == null || l.qty().compareTo(ZERO) <= 0) {
                throw new BizException("OMS_QTY_INVALID", 400, "行数量必须为正: " + l.qty());
            }
            if (l.unitPrice() == null || l.unitPrice().compareTo(ZERO) < 0) {
                throw new BizException("OMS_QTY_INVALID", 400, "单价不能为负: " + l.unitPrice());
            }
        }
        Shop shop = shopMapper.selectOne(new QueryWrapper<Shop>().eq("code", shopCode).eq("enabled", 1));
        if (shop == null) {
            throw new BizException("OMS_SHOP_NOT_FOUND", 400, "店铺不存在或未启用: " + shopCode);
        }
        Long customerId = null;
        if (customerCode != null && !customerCode.isBlank()) {
            Customer c = customerMapper.selectOne(new QueryWrapper<Customer>().eq("code", customerCode));
            if (c == null) throw new BizException("OMS_SHOP_NOT_FOUND", 400, "客户不存在: " + customerCode);
            customerId = c.getId();
        }
        if (warehouseId == null) {
            throw new BizException("OMS_QTY_INVALID", 400, "warehouseId 必填（一单一仓）");
        }

        LocalDateTime now = LocalDateTime.now();
        String no = nextOrderNo(now);
        BigDecimal total = ZERO;
        List<SalesOrderLine> entities = new ArrayList<>();
        int lineNo = 1;
        for (LineReq l : lines) {
            BigDecimal amount = l.unitPrice().multiply(l.qty()).setScale(2, java.math.RoundingMode.HALF_UP);
            total = total.add(amount);
            SalesOrderLine e = new SalesOrderLine();
            e.setLineNo(lineNo++);
            e.setSkuId(l.skuId());
            e.setQty(l.qty());
            e.setUnitPrice(l.unitPrice());
            e.setAmount(amount);
            entities.add(e);
        }

        SalesOrder o = new SalesOrder();
        o.setNo(no);
        o.setShopId(shop.getId());
        o.setCustomerId(customerId);
        o.setStatus("DRAFT");
        o.setWarehouseId(warehouseId);
        o.setTotalAmount(total);
        o.setCurrency("CNY");
        o.setCreatedAt(now);
        o.setUpdatedAt(now);
        o.setVersion(0);
        orderMapper.insert(o);
        for (SalesOrderLine e : entities) {
            e.setOrderId(o.getId());
            lineMapper.insert(e);
        }
        return detail(no);
    }

    private String nextOrderNo(LocalDateTime now) {
        String day = now.format(DAY);
        String max = orderMapper.maxNoOfDay(day);
        int seq = 1;
        if (max != null && max.length() > 10) {
            seq = Integer.parseInt(max.substring(max.length() - 4)) + 1;
        }
        return "SO" + day + String.format("%04d", seq);
    }

    // ---------------- 查询 ----------------

    public Map<String, Object> list(String status, String shopCode, int page, int size) {
        QueryWrapper<SalesOrder> q = new QueryWrapper<>();
        if (status != null && !status.isBlank()) q.eq("status", status);
        if (shopCode != null && !shopCode.isBlank()) {
            Shop s = shopMapper.selectOne(new QueryWrapper<Shop>().eq("code", shopCode));
            q.eq("shop_id", s == null ? -1 : s.getId());
        }
        q.orderByDesc("created_at").orderByDesc("id");
        int p = Math.max(page, 0), sz = Math.min(Math.max(size, 1), 200);
        q.last("LIMIT " + sz + " OFFSET " + (p * sz));
        List<Map<String, Object>> items = new ArrayList<>();
        for (SalesOrder o : orderMapper.selectList(q)) items.add(header(o));
        return Map.of("items", items);
    }

    public Map<String, Object> detail(String no) {
        SalesOrder o = require(no);
        Map<String, Object> m = header(o);
        List<Map<String, Object>> ls = new ArrayList<>();
        for (SalesOrderLine l : orderMapper.linesOf(o.getId())) {
            Map<String, Object> lm = new LinkedHashMap<>();
            lm.put("lineNo", l.getLineNo());
            lm.put("skuId", l.getSkuId());
            lm.put("qty", l.getQty());
            lm.put("unitPrice", l.getUnitPrice());
            lm.put("amount", l.getAmount());
            ls.add(lm);
        }
        m.put("lines", ls);
        List<Map<String, Object>> hs = new ArrayList<>();
        List<HandoffCall> calls = handoffMapper.byOrder(no);
        int from = Math.max(0, calls.size() - 5);
        for (HandoffCall c : calls.subList(from, calls.size())) hs.add(handoffView(c));
        m.put("recentHandoffs", hs);
        return m;
    }

    public List<Map<String, Object>> handoffs(String orderNo, int page, int size) {
        QueryWrapper<HandoffCall> q = new QueryWrapper<>();
        if (orderNo != null && !orderNo.isBlank()) q.eq("order_no", orderNo);
        q.orderByDesc("id");
        int p = Math.max(page, 0), sz = Math.min(Math.max(size, 1), 200);
        q.last("LIMIT " + sz + " OFFSET " + (p * sz));
        List<Map<String, Object>> out = new ArrayList<>();
        for (HandoffCall c : handoffMapper.selectList(q)) out.add(handoffView(c));
        return out;
    }

    private Map<String, Object> header(SalesOrder o) {
        Shop s = shopMapper.selectById(o.getShopId());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("no", o.getNo());
        m.put("shopCode", s == null ? null : s.getCode());
        m.put("status", o.getStatus());
        m.put("warehouseId", o.getWarehouseId());
        m.put("totalAmount", o.getTotalAmount());
        m.put("currency", o.getCurrency());
        m.put("erpReservationNo", o.getErpReservationNo());
        m.put("erpShipmentNo", o.getErpShipmentNo());
        m.put("lastErrorCode", o.getLastErrorCode());
        m.put("lastErrorMsg", o.getLastErrorMsg());
        m.put("createdAt", o.getCreatedAt());
        m.put("updatedAt", o.getUpdatedAt());
        return m;
    }

    private Map<String, Object> handoffView(HandoffCall c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("target", c.getTarget());
        m.put("method", c.getMethod());
        m.put("idemKey", c.getIdemKey());
        m.put("attempt", c.getAttempt());
        m.put("responseCode", c.getResponseCode());
        m.put("result", c.getResult());
        m.put("errorCode", c.getErrorCode());
        m.put("costMs", c.getCostMs());
        m.put("requestSha256", c.getRequestSha256());
        m.put("createdAt", c.getCreatedAt());
        return m;
    }

    private SalesOrder require(String no) {
        SalesOrder o = orderMapper.selectOne(new QueryWrapper<SalesOrder>().eq("no", no));
        if (o == null) throw new BizException("OMS_ORDER_NOT_FOUND", 404, "订单不存在: " + no);
        return o;
    }
}
