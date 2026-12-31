package com.stocktruth.erp.purchase;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 到货通知（Advanced Shipping Notice）。单号 DH。状态 CREATED / RECEIVED / CANCELLED。 */
@Data
@TableName("asn")
public class Asn {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private Long orderId;
    private String status;
    private LocalDate expectedArrival;
    private LocalDateTime createdAt;
}
