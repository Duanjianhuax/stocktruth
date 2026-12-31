package com.stocktruth.erp.stocktake;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("stocktake_line")
public class StocktakeLine {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long stocktakeId;
    private Long skuId;
    private Long batchId;
    private String status;
    private BigDecimal bookQty;
    private BigDecimal actualQty;
    private BigDecimal diffQty;
    private String reasonCode;
    private Long ledgerId;
}
