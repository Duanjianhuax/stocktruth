package com.stocktruth.erp.inventory;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("inventory")
public class Inventory {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long skuId;
    private Long warehouseId;
    private Long batchId;
    private String status;
    private BigDecimal qtyOnHand;
    private BigDecimal qtyLocked;
    private BigDecimal unitCost;
    private Integer version;
}
