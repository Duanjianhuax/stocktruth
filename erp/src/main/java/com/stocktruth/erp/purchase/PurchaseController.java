package com.stocktruth.erp.purchase;

import com.stocktruth.erp.common.BizException;
import com.stocktruth.erp.common.IdempotencyService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/erp")
@RequiredArgsConstructor
public class PurchaseController {

    private final PurchaseService purchaseService;
    private final AsnService asnService;
    private final ReceiptService receiptService;
    private final IdempotencyService idempotency;

    // ---------- 采购申请 ----------

    @PostMapping("/requisitions")
    public Object createRequisition(@RequestHeader(value = "X-Idem-Key", required = false) String idemKey,
                                    @RequestHeader(value = "X-Operator", required = false, defaultValue = "system") String operator,
                                    @RequestBody PrReq req) {
        if (req.lines() == null || req.lines().isEmpty()) {
            throw new BizException("INVALID_REQUEST", 400, "申请明细为空");
        }
        String applicant = req.applicant() != null ? req.applicant() : operator;
        return idempotency.execute("PR_CREATE", idemKey, req,
                () -> purchaseService.createRequisition(applicant, req.remark(), req.lines()));
    }

    @GetMapping("/requisitions")
    public List<PurchaseRequisition> listRequisitions(@RequestParam(required = false) String status) {
        return purchaseService.listRequisitions(status);
    }

    @GetMapping("/requisitions/{no}")
    public Map<String, Object> requisitionDetail(@PathVariable String no) {
        return purchaseService.requisitionDetail(no);
    }

    @PostMapping("/requisitions/{no}/submit")
    public Map<String, Object> submitRequisition(@PathVariable String no) {
        return purchaseService.submitRequisition(no);
    }

    @PostMapping("/requisitions/{no}/convert")
    public Map<String, Object> convertRequisition(@PathVariable String no,
                                                  @RequestBody ConvertReq req) {
        PurchaseService.CreateOrderCmd cmd = new PurchaseService.CreateOrderCmd(
                req.supplierId(), req.warehouseId(), no, req.expectedDate(), req.lines());
        return purchaseService.createOrder(cmd);
    }

    // ---------- 采购订单 ----------

    @PostMapping("/purchase-orders")
    public Object createOrder(@RequestHeader(value = "X-Idem-Key", required = false) String idemKey,
                              @RequestBody CreateOrderReq req) {
        if (req.lines() == null || req.lines().isEmpty()) {
            throw new BizException("INVALID_REQUEST", 400, "订单明细为空");
        }
        String scope = req.requisitionNo() != null && !req.requisitionNo().isBlank() ? "PO_CONVERT" : "PO_CREATE";
        PurchaseService.CreateOrderCmd cmd = new PurchaseService.CreateOrderCmd(
                req.supplierId(), req.warehouseId(), req.requisitionNo(), req.expectedDate(), req.lines());
        return idempotency.execute(scope, idemKey, req, () -> purchaseService.createOrder(cmd));
    }

    @GetMapping("/purchase-orders")
    public List<Map<String, Object>> listOrders(@RequestParam(required = false) String status,
                                                @RequestParam(required = false) Long supplierId) {
        return purchaseService.listOrders(status, supplierId);
    }

    @GetMapping("/purchase-orders/{no}")
    public Map<String, Object> orderDetail(@PathVariable String no) {
        return purchaseService.orderDetail(no);
    }

    @PostMapping("/purchase-orders/{no}/confirm")
    public Object confirmOrder(@RequestHeader(value = "X-Idem-Key", required = false) String idemKey,
                               @PathVariable String no) {
        return idempotency.execute("PO_CONFIRM", idemKey, Map.of("no", no),
                () -> purchaseService.confirmOrder(no));
    }

    @PostMapping("/purchase-orders/{no}/cancel")
    public Map<String, Object> cancelOrder(@PathVariable String no) {
        return purchaseService.cancelOrder(no);
    }

    // ---------- 到货通知 ----------

    @PostMapping("/asns")
    public Object createAsn(@RequestHeader(value = "X-Idem-Key", required = false) String idemKey,
                            @RequestBody AsnReq req) {
        return idempotency.execute("ASN_CREATE", idemKey, req,
                () -> asnService.create(req.orderNo(), req.expectedArrival(), req.lines()));
    }

    @GetMapping("/asns")
    public List<Asn> listAsns(@RequestParam(required = false) String orderNo) {
        return asnService.list(orderNo);
    }

    @PostMapping("/asns/{no}/cancel")
    public Map<String, Object> cancelAsn(@PathVariable String no) {
        return asnService.cancel(no);
    }

    // ---------- 收货入库 ----------

    @PostMapping("/receipts")
    public Object createReceipt(@RequestHeader(value = "X-Idem-Key", required = false) String idemKey,
                                @RequestHeader(value = "X-Operator", required = false, defaultValue = "system") String operator,
                                @RequestBody ReceiptService.ReceiptCmd req) {
        return idempotency.execute("RECEIPT", idemKey, req,
                () -> receiptService.createReceipt(req, operator));
    }

    @GetMapping("/receipts")
    public List<Map<String, Object>> listReceipts(@RequestParam(required = false) String status) {
        return receiptService.list(status);
    }

    @GetMapping("/receipts/{no}")
    public Map<String, Object> receiptDetail(@PathVariable String no) {
        return receiptService.receiptDetail(no);
    }

    @PostMapping("/receipts/{no}/qc")
    public Object qc(@RequestHeader(value = "X-Idem-Key", required = false) String idemKey,
                     @RequestHeader(value = "X-Operator", required = false, defaultValue = "system") String operator,
                     @PathVariable String no,
                     @RequestBody QcReq req) {
        return idempotency.execute("QC", idemKey, req,
                () -> receiptService.qc(no, req.lines(), operator));
    }

    public record PrReq(String applicant, String remark, List<PurchaseService.PrLine> lines) {}
    public record ConvertReq(Long supplierId, Long warehouseId, LocalDate expectedDate,
                             List<PurchaseService.OrderLineCmd> lines) {}
    public record CreateOrderReq(Long supplierId, Long warehouseId, String requisitionNo,
                                 LocalDate expectedDate, List<PurchaseService.OrderLineCmd> lines) {}
    public record AsnReq(String orderNo, LocalDate expectedArrival, List<AsnService.AsnLineCmd> lines) {}
    public record QcReq(List<ReceiptService.QcLineCmd> lines) {}
}
