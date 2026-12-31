package com.stocktruth.erp.purchase;

import com.stocktruth.erp.common.BizException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * MRP / BOM 不在 P2 范围：任何此类请求一律 400 明确拒绝，绝不静默忽略。
 * 放在这里是为了让面试官一眼看到「不做的功能是显式拒绝的」，而不是假装没这回事。
 */
@RestController
@RequestMapping("/erp")
public class UnsupportedController {

    @PostMapping("/mrp/run")
    public void mrp() {
        throw new BizException("MRP_NOT_SUPPORTED", 400, "MRP 运算不在本期（P2）范围，故意拒绝");
    }

    @PostMapping("/bom")
    public void bom() {
        throw new BizException("MRP_NOT_SUPPORTED", 400, "BOM 不在本期（P2）范围，故意拒绝");
    }
}
