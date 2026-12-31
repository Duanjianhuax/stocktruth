package com.stocktruth.erp.masterdata;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.stocktruth.erp.common.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MasterDataService {

    private final WarehouseMapper warehouseMapper;
    private final SkuMapper skuMapper;
    private final BatchMapper batchMapper;

    public List<Warehouse> listWarehouses() {
        return warehouseMapper.selectList(new QueryWrapper<Warehouse>().orderByAsc("id"));
    }

    public Warehouse createWarehouse(String code, String name) {
        Warehouse w = new Warehouse();
        w.setCode(code);
        w.setName(name);
        w.setEnabled(1);
        try {
            warehouseMapper.insert(w);
        } catch (DuplicateKeyException e) {
            throw new BizException("DUPLICATE_CODE", 400, "仓库编码已存在: " + code);
        }
        return w;
    }

    public List<Sku> listSkus(String keyword) {
        QueryWrapper<Sku> q = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            q.and(w -> w.like("code", keyword).or().like("name", keyword));
        }
        q.orderByAsc("id");
        return skuMapper.selectList(q);
    }

    public Sku createSku(String code, String name, String spec, String unit, Integer shelfLifeDays) {
        Sku s = new Sku();
        s.setCode(code);
        s.setName(name);
        s.setSpec(spec);
        s.setUnit(unit == null || unit.isBlank() ? "箱" : unit);
        s.setShelfLifeDays(shelfLifeDays);
        s.setEnabled(1);
        try {
            skuMapper.insert(s);
        } catch (DuplicateKeyException e) {
            throw new BizException("DUPLICATE_CODE", 400, "SKU 编码已存在: " + code);
        }
        return s;
    }

    public Sku requireSku(Long skuId) {
        if (skuId == null) throw new BizException("SKU_NOT_FOUND", 404, "skuId 为空");
        Sku s = skuMapper.selectById(skuId);
        if (s == null) throw new BizException("SKU_NOT_FOUND", 404, "SKU 不存在: " + skuId);
        return s;
    }

    public Warehouse requireWarehouse(Long warehouseId) {
        if (warehouseId == null) throw new BizException("INVALID_REQUEST", 400, "warehouseId 为空");
        Warehouse w = warehouseMapper.selectById(warehouseId);
        if (w == null) throw new BizException("INVALID_REQUEST", 400, "仓库不存在: " + warehouseId);
        return w;
    }

    public Batch requireBatch(Long batchId) {
        if (batchId == null) throw new BizException("BATCH_NOT_FOUND", 404, "batchId 为空");
        Batch b = batchMapper.selectById(batchId);
        if (b == null) throw new BizException("BATCH_NOT_FOUND", 404, "批次不存在: " + batchId);
        return b;
    }

    public Batch requireBatchNullable(Long batchId) {
        return batchMapper.selectById(batchId);
    }

    /** 校验批次归属该 SKU，不符 → BATCH_SKU_MISMATCH。 */
    public Batch requireBatchOfSku(Long batchId, Long skuId) {
        Batch b = requireBatch(batchId);
        if (!b.getSkuId().equals(skuId)) {
            throw new BizException("BATCH_SKU_MISMATCH", 400,
                    "批次 " + batchId + " 不属于 SKU " + skuId);
        }
        return b;
    }

    public List<Batch> listBatches(Long skuId) {
        QueryWrapper<Batch> q = new QueryWrapper<>();
        if (skuId != null) q.eq("sku_id", skuId);
        q.orderByAsc("expiry_date").orderByAsc("id");
        return batchMapper.selectList(q);
    }

    public Batch createBatch(Long skuId, String batchNo, LocalDate productionDate, LocalDate expiryDate) {
        requireSku(skuId);
        if (productionDate == null || expiryDate == null
                || !expiryDate.isAfter(productionDate)) {
            throw new BizException("BATCH_INVALID_PERIOD", 400, "效期必须晚于生产日期");
        }
        Batch b = new Batch();
        b.setSkuId(skuId);
        b.setBatchNo(batchNo);
        b.setProductionDate(productionDate);
        b.setExpiryDate(expiryDate);
        try {
            batchMapper.insert(b);
        } catch (DuplicateKeyException e) {
            throw new BizException("DUPLICATE_CODE", 400, "该 SKU 下批次号已存在: " + batchNo);
        }
        return b;
    }
}
