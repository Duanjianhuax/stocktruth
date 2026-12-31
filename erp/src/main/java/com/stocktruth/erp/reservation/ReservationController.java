package com.stocktruth.erp.reservation;

import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.common.IdempotencyService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/erp")
@RequiredArgsConstructor
public class ReservationController {

    private final ReservationService service;
    private final IdempotencyService idempotency;

    @PostMapping("/reservations")
    public Object create(@RequestHeader(value = "X-Idem-Key", required = false) String idemKey,
                         @RequestHeader(value = "X-Operator", required = false, defaultValue = "system") String operator,
                         @RequestBody CreateReq req) {
        return idempotency.execute("RESERVATION_CREATE", idemKey, req,
                () -> service.create(req.skuId(), req.warehouseId(), req.qty(),
                        req.channel(), req.ttlSeconds(), operator));
    }

    @GetMapping("/reservations/{no}")
    public Map<String, Object> get(@PathVariable String no) {
        return service.get(no);
    }

    @GetMapping("/reservations")
    public List<Reservation> list(@RequestParam(required = false) String status,
                                  @RequestParam(required = false) Long skuId,
                                  @RequestParam(required = false) Long warehouseId) {
        return service.list(status, skuId, warehouseId);
    }

    @PostMapping("/reservations/{no}/commit")
    public Object commit(@RequestHeader(value = "X-Idem-Key", required = false) String idemKey,
                         @PathVariable String no) {
        return idempotency.execute("RESERVATION_COMMIT", idemKey, Map.of("no", no),
                () -> service.commit(no));
    }

    @DeleteMapping("/reservations/{no}")
    public Object release(@RequestHeader(value = "X-Idem-Key", required = false) String idemKey,
                          @PathVariable String no) {
        return idempotency.execute("RESERVATION_RELEASE", idemKey, Map.of("no", no),
                () -> service.release(no));
    }

    @PostMapping("/reservations/{no}/shipped")
    public Object shipped(@RequestHeader(value = "X-Idem-Key", required = false) String idemKey,
                          @PathVariable String no) {
        return idempotency.execute("RESERVATION_SHIP", idemKey, Map.of("no", no),
                () -> service.ship(no));
    }

    @GetMapping("/reports/fefo-plan")
    public Map<String, Object> fefoPlan(@RequestParam(required = false) Long skuId,
                                        @RequestParam(required = false) Long warehouseId,
                                        @RequestParam(required = false) BigDecimal qty) {
        return service.fefoPlan(skuId, warehouseId, qty);
    }

    public record CreateReq(Long skuId, Long warehouseId, BigDecimal qty, String channel, Long ttlSeconds) {}
}
