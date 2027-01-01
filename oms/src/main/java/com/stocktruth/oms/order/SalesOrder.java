package com.stocktruth.oms.order;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 销售订单头。一单一仓。
 * 关于库存：本表不存任何库存数字，与库存相关的只有 erp_reservation_no / erp_shipment_no 两个单号引用。
 */
@Data
@TableName("sales_order")
public class SalesOrder {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private Long shopId;
    private Long customerId;
    private String status;
    private Long warehouseId;
    private BigDecimal totalAmount;
    private String currency;
    private String erpReservationNo;
    private String erpShipmentNo;
    private String lastErrorCode;
    private String lastErrorMsg;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer version;
}
