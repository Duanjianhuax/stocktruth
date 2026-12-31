package com.stocktruth.erp.purchase;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("purchase_requisition_line")
public class PurchaseRequisitionLine {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long requisitionId;
    private Long skuId;
    private BigDecimal qty;
}
