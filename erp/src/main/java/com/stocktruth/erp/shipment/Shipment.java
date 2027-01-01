package com.stocktruth.erp.shipment;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 出库单头。一张预占单只允许一张出库单（uk_ship_rsv 兜底）。 */
@Data
@TableName("shipment")
public class Shipment {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private String reservationNo;
    private Long warehouseId;
    private String channel;
    private String externalNo;
    private BigDecimal qtyTotal;
    private LocalDateTime shippedAt;
    private LocalDateTime createdAt;
}
