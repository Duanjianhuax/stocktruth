package com.stocktruth.erp.inventory;

import com.fasterxml.jackson.databind.JsonNode;
import com.stocktruth.erp.common.IdempotencyService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/erp")
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryService service;
    private final IdempotencyService idempotency;

    @PostMapping("/inventory/opening")
    public JsonNode opening(@RequestHeader(value = "X-Idem-Key", required = false) String idemKey,
                            @RequestHeader(value = "X-Operator", required = false, defaultValue = "system") String operator,
                            @RequestBody OpeningReq req) {
        List<OpeningLine> lines = req.lines();
        return idempotency.execute("OPENING", idemKey, req,
                () -> service.opening(operator, lines));
    }

    @GetMapping("/inventory")
    public List<InventoryRow> inventory(@RequestParam(required = false) Long skuId,
                                        @RequestParam(required = false) Long warehouseId,
                                        @RequestParam(required = false) String status) {
        return service.query(skuId, warehouseId, status);
    }

    @GetMapping("/inventory/{id}/ledger")
    public List<InventoryLedger> ledger(@PathVariable Long id,
                                        @RequestParam(required = false) String from,
                                        @RequestParam(required = false) String to) {
        return service.ledger(id, from, to);
    }

    @GetMapping("/reports/available")
    public List<Map<String, Object>> availableReport(@RequestParam(required = false) Long skuId) {
        return service.availableReport(skuId);
    }

    /** 过期仍在 AVAILABLE 的可用量：正常为 0，非 0 即账实差异信号必须显式报出。 */
    @GetMapping("/reports/expired-available")
    public Map<String, Object> expiredAvailable(@RequestParam(required = false) Long skuId) {
        return Map.of("skuId", skuId == null ? "" : skuId,
                "expiredAvailableQty", service.expiredAvailableQty(skuId));
    }

    @GetMapping("/reports/ledger-trace")
    public List<InventoryLedger> ledgerTrace(@RequestParam String bizNo) {
        return service.ledgerTrace(bizNo);
    }

    public record OpeningReq(List<OpeningLine> lines) {}
}
