package com.stocktruth.erp.reservation;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 预占行：一行 = 一个台账行（批次）的锁定量；expiry_date 为建单时快照（FEFO 证据不依赖 join）。 */
@Data
@TableName("reservation_line")
public class ReservationLine {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long reservationId;
    private Long inventoryId;
    private Long batchId;
    private LocalDate expiryDate;
    private BigDecimal qty;
    private Integer seq;
    private Long lockLedgerId;
}
