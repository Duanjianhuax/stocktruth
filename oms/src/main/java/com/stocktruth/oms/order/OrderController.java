package com.stocktruth.oms.order;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/oms")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final OrderActions actions;

    @PostMapping("/orders")
    public Map<String, Object> create(@RequestBody CreateOrderReq req) {
        return orderService.createOrder(req.shopCode(), req.warehouseId(), req.customerCode(), req.lines());
    }

    @GetMapping("/orders")
    public Map<String, Object> list(@RequestParam(required = false) String status,
                                    @RequestParam(required = false) String shopCode,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        return orderService.list(status, shopCode, page, size);
    }

    @GetMapping("/orders/{no}")
    public Map<String, Object> detail(@PathVariable String no) {
        return orderService.detail(no);
    }

    @PostMapping("/orders/{no}/submit")
    public Map<String, Object> submit(@PathVariable String no) {
        return actions.submit(no);
    }

    @PostMapping("/orders/{no}/ship")
    public Map<String, Object> ship(@PathVariable String no) {
        return actions.ship(no);
    }

    @PostMapping("/orders/{no}/cancel")
    public Map<String, Object> cancel(@PathVariable String no) {
        return actions.cancel(no);
    }

    @PostMapping("/orders/{no}/retry")
    public Map<String, Object> retry(@PathVariable String no) {
        return actions.retry(no);
    }

    @PostMapping("/orders/{no}/close")
    public Map<String, Object> close(@PathVariable String no) {
        return actions.close(no);
    }

    @GetMapping("/handoffs")
    public Map<String, Object> handoffs(@RequestParam(required = false) String orderNo,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "50") int size) {
        return Map.of("items", orderService.handoffs(orderNo, page, size));
    }

    public record CreateOrderReq(String shopCode, Long warehouseId, String customerCode, List<LineReq> lines) {}
}
