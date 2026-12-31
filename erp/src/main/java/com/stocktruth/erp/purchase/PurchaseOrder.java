package com.stocktruth.erp.purchase;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 采购订单。单号 CG。状态 DRAFT / CONFIRMED / PARTIAL_RECEIVED / RECEIVED / CANCELLED。 */
@Data
@TableName("purchase_order")
public class PurchaseOrder {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private Long supplierId;
    private Long warehouseId;
    private String requisitionNo;
    private String status;
    private BigDecimal totalAmount;
    private LocalDate expectedDate;
    private LocalDateTime createdAt;
    private LocalDateTime confirmedAt;
    private Integer version;
}
