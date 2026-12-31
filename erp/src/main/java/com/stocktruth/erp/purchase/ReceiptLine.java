package com.stocktruth.erp.purchase;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("receipt_line")
public class ReceiptLine {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long receiptId;
    private Long orderLineId;
    private Long skuId;
    private Long batchId;
    private BigDecimal qty;
    private BigDecimal passQty;
    private BigDecimal failQty;
    private BigDecimal unitPrice;
}
