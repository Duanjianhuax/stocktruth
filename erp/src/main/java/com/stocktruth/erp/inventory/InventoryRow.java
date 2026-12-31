package com.stocktruth.erp.inventory;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 台账行 + 计算字段（available = AVAILABLE 时 qty_on_hand - qty_locked，否则 0）。 */
@Data
public class InventoryRow {
    private Long id;
    private Long skuId;
    private String skuCode;
    private String skuName;
    private Long warehouseId;
    private String warehouseName;
    private Long batchId;
    private String batchNo;
    private LocalDate expiryDate;
    private String status;
    private BigDecimal qtyOnHand;
    private BigDecimal qtyLocked;
    private BigDecimal availableQty;
    private BigDecimal unitCost;
}
