package com.stocktruth.erp.inventory;

import java.math.BigDecimal;

public record OpeningLine(Long skuId, Long warehouseId, Long batchId, String status,
                          BigDecimal qty, BigDecimal unitCost) {}
