package com.stocktruth.erp.reservation;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 预占单头。单号 RSV。状态 CREATED / COMMITTED / RELEASED / EXPIRED / SHIPPED。一张单 = 一个 SKU × 一个仓。 */
@Data
@TableName("reservation")
public class Reservation {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private Long skuId;
    private Long warehouseId;
    private BigDecimal qty;
    private String status;
    private String channel;
    private LocalDateTime expiresAt;
    private String releaseReason;
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime committedAt;
    private LocalDateTime releasedAt;
    private LocalDateTime shippedAt;
    private Integer version;
}
