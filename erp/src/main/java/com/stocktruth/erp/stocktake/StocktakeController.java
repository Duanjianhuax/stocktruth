package com.stocktruth.erp.stocktake;

import com.fasterxml.jackson.databind.JsonNode;
import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.common.IdempotencyService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/erp/stocktakes")
@RequiredArgsConstructor
public class StocktakeController {

    private final StocktakeService service;
    private final IdempotencyService idempotency;

    @PostMapping
    public JsonNode create(@RequestHeader(value = "X-Idem-Key", required = false) String idemKey,
                           @RequestHeader(value = "X-Operator", required = false, defaultValue = "system") String operator,
                           @RequestBody CreateReq req) {
        if (req.warehouseId() == null) {
            throw new BizException("INVALID_REQUEST", 400, "warehouseId 不能为空");
        }
        // 建单显式幂等（P2 起走 STOCKTAKE_CREATE scope）；未带键 → 400 IDEM_KEY_REQUIRED
        return idempotency.execute("STOCKTAKE_CREATE", idemKey, req,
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
    public JsonNode confirm(@PathVariable String no,
                            @RequestHeader(value = "X-Idem-Key", required = false) String idemKey,
                            @RequestHeader(value = "X-Operator", required = false, defaultValue = "system") String operator,
                            @RequestBody ConfirmReq req) {
        if (req.lines() == null || req.lines().isEmpty()) {
            throw new BizException("INVALID_REQUEST", 400, "确认明细为空");
        }
        return idempotency.execute("STOCKTAKE_CONFIRM", idemKey,
                Map.of("no", no, "lines", req.lines()),
                () -> service.confirm(no, req.lines(), operator));
    }

    public record CreateReq(Long warehouseId, String remark) {}
    public record ConfirmReq(List<StocktakeService.ConfirmLine> lines) {}
}
