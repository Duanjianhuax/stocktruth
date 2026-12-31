package com.stocktruth.erp.inventory;

import lombok.Data;

import java.math.BigDecimal;

/** 按 SKU+批次聚合的可用量（SQL GROUP BY 结果行）。 */
@Data
public class SkuBatchAvail {
    private Long skuId;
    private Long batchId;
    private BigDecimal availableQty;
}
