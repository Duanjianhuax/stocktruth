package com.stocktruth.erp.stocktake;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.common.DocNoGenerator;
import com.stocktruth.erp.inventory.Inventory;
import com.stocktruth.erp.inventory.InventoryLedger;
import com.stocktruth.erp.inventory.InventoryMapper;
import com.stocktruth.erp.inventory.InventoryService;
import com.stocktruth.erp.masterdata.MasterDataService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class StocktakeService {

    private final StocktakeMapper stocktakeMapper;
    private final StocktakeLineMapper lineMapper;
    private final InventoryMapper inventoryMapper;
    private final InventoryService inventoryService;
    private final DocNoGenerator docNo;
    private final MasterDataService masterData;

    @Transactional
    public Map<String, Object> create(Long warehouseId, String remark, String operator) {
        masterData.requireWarehouse(warehouseId);
        String no = docNo.next("ST");
        Stocktake st = new Stocktake();
        st.setNo(no);
        st.setWarehouseId(warehouseId);
        st.setStatus("DRAFT");
        st.setRemark(remark);
        st.setCreatedBy(operator);
        st.setCreatedAt(LocalDateTime.now());
        st.setVersion(0);
        stocktakeMapper.insert(st);

        List<Inventory> invs = inventoryMapper.selectList(new QueryWrapper<Inventory>()
                .eq("warehouse_id", warehouseId).eq("status", "AVAILABLE").orderByAsc("id"));
        for (Inventory inv : invs) {
            StocktakeLine line = new StocktakeLine();
            line.setStocktakeId(st.getId());
            line.setSkuId(inv.getSkuId());
            line.setBatchId(inv.getBatchId());
            line.setStatus(inv.getStatus());
            line.setBookQty(inv.getQtyOnHand());
            line.setActualQty(inv.getQtyOnHand());
            line.setDiffQty(BigDecimal.ZERO);
            lineMapper.insert(line);
        }
        return detail(no);
    }

    public Stocktake requireStocktake(String no) {
        Stocktake st = stocktakeMapper.selectOne(new QueryWrapper<Stocktake>().eq("no", no));
        if (st == null) throw new BizException("INVALID_REQUEST", 404, "盘点单不存在: " + no);
        return st;
    }

    public List<Stocktake> list(String status) {
        QueryWrapper<Stocktake> q = new QueryWrapper<>();
        if (status != null && !status.isBlank()) q.eq("status", status);
        q.orderByDesc("id");
        return stocktakeMapper.selectList(q);
    }

    public Map<String, Object> detail(String no) {
        Stocktake st = requireStocktake(no);
        List<StocktakeLine> lines = lineMapper.selectList(
                new QueryWrapper<StocktakeLine>().eq("stocktake_id", st.getId()).orderByAsc("id"));
        Map<String, Object> m = new HashMap<>();
        m.put("stocktake", st);
        m.put("lines", lines);
        return m;
    }

    @Transactional
    public Map<String, Object> confirm(String no, List<ConfirmLine> lines, String operator) {
        Stocktake st = requireStocktake(no);
        if (!"DRAFT".equals(st.getStatus())) {
            throw new BizException("STOCKTAKE_ALREADY_CONFIRMED", 409, "盘点单已确认: " + no);
        }
        List<StocktakeLine> dbLines = lineMapper.selectList(
                new QueryWrapper<StocktakeLine>().eq("stocktake_id", st.getId()).orderByAsc("id"));
        Map<Long, StocktakeLine> byId = new HashMap<>();
        for (StocktakeLine l : dbLines) byId.put(l.getId(), l);

        // 先全量校验，保证"整单不落"
        Set<Long> submitted = new HashSet<>();
        for (ConfirmLine cl : lines) {
            StocktakeLine line = byId.get(cl.lineId());
            if (line == null) {
                throw new BizException("INVALID_REQUEST", 400, "明细不属于该盘点单: " + cl.lineId());
            }
            if (!submitted.add(cl.lineId())) {
                throw new BizException("DUPLICATE_LINE_IN_REQUEST", 400, "明细重复提交: " + cl.lineId());
            }
            if (cl.actualQty() == null || cl.actualQty().compareTo(BigDecimal.ZERO) < 0) {
                throw new BizException("QTY_NEGATIVE", 400, "实盘数不能为负: " + cl.lineId());
            }
        }

        // CAS 抢到确认权；失败即被并发抢先，返回 409
        int cas = stocktakeMapper.confirmCas(no, st.getVersion(), LocalDateTime.now());
        if (cas != 1) {
            throw new BizException("STOCKTAKE_ALREADY_CONFIRMED", 409, "盘点单已被确认: " + no);
        }

        LocalDateTime now = LocalDateTime.now();
        List<Map<String, Object>> diffs = new ArrayList<>();
        for (ConfirmLine cl : lines) {
            StocktakeLine line = byId.get(cl.lineId());
            BigDecimal actual = cl.actualQty();
            BigDecimal diff = actual.subtract(line.getBookQty());

            line.setActualQty(actual);
            line.setDiffQty(diff);
            line.setReasonCode(cl.reasonCode());

            if (diff.compareTo(BigDecimal.ZERO) != 0) {
                Inventory inv = inventoryMapper.selectOne(new QueryWrapper<Inventory>()
                        .eq("sku_id", line.getSkuId())
                        .eq("warehouse_id", st.getWarehouseId())
                        .eq("batch_id", line.getBatchId())
                        .eq("status", line.getStatus()));
                if (inv == null) {
                    throw new BizException("INVALID_REQUEST", 400, "台账行缺失: sku " + line.getSkuId());
                }
                // qty_locked 守门：回写后账面不得低于已锁定
                if (actual.compareTo(inv.getQtyLocked()) < 0) {
                    throw new BizException("QTY_BELOW_LOCKED", 400,
                            "实盘数低于锁定数: actual=" + actual + " locked=" + inv.getQtyLocked());
                }
                // 回写 qty_on_hand（qty_locked 不动）
                int upd = inventoryMapper.updateQtyOnHand(inv.getId(), actual, inv.getVersion());
                if (upd != 1) {
                    throw new BizException("INVALID_REQUEST", 409, "台账并发冲突，请重试");
                }
                InventoryLedger led = inventoryService.writeLedger(inv, diff, actual,
                        "STOCKTAKE_ADJUST", no, operator, cl.reasonCode(), now);
                line.setLedgerId(led.getId());
                Map<String, Object> d = new HashMap<>();
                d.put("lineId", line.getId());
                d.put("diffQty", diff);
                d.put("ledgerId", led.getId());
                diffs.add(d);
            }
            lineMapper.updateById(line);
        }
        Map<String, Object> result = detail(no);
        result.put("diffs", diffs);
        return result;
    }

    public record ConfirmLine(Long lineId, BigDecimal actualQty, String reasonCode) {}
}
