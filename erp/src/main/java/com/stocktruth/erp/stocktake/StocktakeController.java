package com.stocktruth.erp.stocktake;

import com.stocktruth.erp.common.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/erp/stocktakes")
@RequiredArgsConstructor
public class StocktakeController {

    private final StocktakeService service;
    private final com.stocktruth.erp.inventory.IdempotencyService idempotency;

    @PostMapping
    public Map<String, Object> create(@RequestHeader(value = "X-Idem-Key", required = false) String idemKey,
                                      @RequestHeader(value = "X-Operator", required = false, defaultValue = "system") String operator,
                                      @RequestBody CreateReq req) {
        if (req.warehouseId() == null) {
            throw new BizException("INVALID_REQUEST", 400, "warehouseId 不能为空");
        }
        // 建单不强制幂等键（文档未要求），带了则顺带幂等
        if (idemKey == null || idemKey.isBlank()) {
            return service.create(req.warehouseId(), req.remark(), operator);
        }
        return idempotency.once("stocktake-create:" + idemKey,
                () -> service.create(req.warehouseId(), req.remark(), operator));
    }

    @GetMapping
    public List<Stocktake> list(@RequestParam(required = false) String status) {
        return service.list(status);
    }

    @GetMapping("/{no}")
    public Map<String, Object> detail(@PathVariable String no) {
        return service.detail(no);
    }

    @PostMapping("/{no}/confirm")
    public Map<String, Object> confirm(@PathVariable String no,
                                       @RequestHeader(value = "X-Operator", required = false, defaultValue = "system") String operator,
                                       @RequestBody ConfirmReq req) {
        if (req.lines() == null || req.lines().isEmpty()) {
            throw new BizException("INVALID_REQUEST", 400, "确认明细为空");
        }
        return service.confirm(no, req.lines(), operator);
    }

    public record CreateReq(Long warehouseId, String remark) {}
    public record ConfirmReq(List<StocktakeService.ConfirmLine> lines) {}
}
