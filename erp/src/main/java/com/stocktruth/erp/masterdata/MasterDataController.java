package com.stocktruth.erp.masterdata;

import com.stocktruth.erp.common.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/erp")
@RequiredArgsConstructor
public class MasterDataController {

    private final MasterDataService service;

    @GetMapping("/warehouses")
    public List<Warehouse> warehouses() {
        return service.listWarehouses();
    }

    @PostMapping("/warehouses")
    public Warehouse createWarehouse(@RequestBody WarehouseReq req) {
        if (req.code() == null || req.code().isBlank() || req.name() == null || req.name().isBlank()) {
            throw new BizException("INVALID_REQUEST", 400, "code/name 不能为空");
        }
        return service.createWarehouse(req.code(), req.name());
    }

    @GetMapping("/skus")
    public List<Sku> skus(@RequestParam(required = false) String keyword) {
        return service.listSkus(keyword);
    }

    @PostMapping("/skus")
    public Sku createSku(@RequestBody SkuReq req) {
        if (req.code() == null || req.code().isBlank() || req.name() == null || req.name().isBlank()
                || req.shelfLifeDays() == null) {
            throw new BizException("INVALID_REQUEST", 400, "code/name/shelfLifeDays 不能为空");
        }
        return service.createSku(req.code(), req.name(), req.spec(), req.unit(), req.shelfLifeDays());
    }

    @GetMapping("/batches")
    public List<Batch> batches(@RequestParam(required = false) Long skuId) {
        return service.listBatches(skuId);
    }

    @PostMapping("/batches")
    public Batch createBatch(@RequestBody BatchReq req) {
        if (req.skuId() == null || req.batchNo() == null || req.batchNo().isBlank()) {
            throw new BizException("INVALID_REQUEST", 400, "skuId/batchNo 不能为空");
        }
        return service.createBatch(req.skuId(), req.batchNo(), req.productionDate(), req.expiryDate());
    }

    @GetMapping("/suppliers")
    public List<Supplier> suppliers(@RequestParam(required = false) String keyword) {
        return service.listSuppliers(keyword);
    }

    @PostMapping("/suppliers")
    public Supplier createSupplier(@RequestBody SupplierReq req) {
        if (req.code() == null || req.code().isBlank() || req.name() == null || req.name().isBlank()) {
            throw new BizException("INVALID_REQUEST", 400, "code/name 不能为空");
        }
        return service.createSupplier(req.code(), req.name(), req.contact());
    }

    public record WarehouseReq(String code, String name) {}
    public record SkuReq(String code, String name, String spec, String unit, Integer shelfLifeDays) {}
    public record BatchReq(Long skuId, String batchNo, LocalDate productionDate, LocalDate expiryDate) {}
    public record SupplierReq(String code, String name, String contact) {}
}
