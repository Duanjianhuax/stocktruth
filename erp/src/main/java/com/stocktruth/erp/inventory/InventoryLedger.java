package com.stocktruth.erp.inventory;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("inventory_ledger")
public class InventoryLedger {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long inventoryId;
    private Long skuId;
    private Long warehouseId;
    private Long batchId;
    private String status;
    private String bizType;
    private String bizNo;
    private BigDecimal qtyDelta;
    private BigDecimal lockDelta;
    private BigDecimal costDelta;
    private BigDecimal qtyAfter;
    private String operator;
    private String remark;
    private LocalDateTime occurredAt;
}
