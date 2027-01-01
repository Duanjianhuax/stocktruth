package com.stocktruth.erp.shipment;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/erp")
@RequiredArgsConstructor
public class ShipmentController {

    private final ShipmentService service;

    @GetMapping("/shipments")
    public Map<String, Object> list(@RequestParam(required = false) String from,
                                    @RequestParam(required = false) String to,
                                    @RequestParam(required = false) String reservationNo) {
        return Map.of("items", service.list(from, to, reservationNo));
    }

    @GetMapping("/shipments/{no}")
    public Map<String, Object> get(@PathVariable String no) {
        return service.detail(no);
    }
}
