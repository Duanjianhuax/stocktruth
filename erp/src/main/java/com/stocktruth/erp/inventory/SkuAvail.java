package com.stocktruth.erp.inventory;

import lombok.Data;

import java.math.BigDecimal;

/** 按 SKU 聚合的可用量（SQL GROUP BY 结果行）。 */
@Data
public class SkuAvail {
    private Long skuId;
    private BigDecimal availableQty;
}
