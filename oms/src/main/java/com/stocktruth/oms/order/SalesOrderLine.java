package com.stocktruth.oms.order;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/** 销售订单行。amount = unit_price × qty（仅原价求和，不做优惠/税额/分摊）。 */
@Data
@TableName("sales_order_line")
public class SalesOrderLine {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private Integer lineNo;
    private Long skuId;
    private BigDecimal qty;
    private BigDecimal unitPrice;
    private BigDecimal amount;
}
