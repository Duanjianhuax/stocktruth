package com.stocktruth.erp.shipment;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 出库行。一行对应一条预占行（uk_shipl_resline 兜底）。expiry_date 为预占建单时快照，不 join batch。 */
@Data
@TableName("shipment_line")
public class ShipmentLine {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long shipmentId;
    private Long reservationLineId;
    private Long skuId;
    private Long batchId;
    private Long inventoryId;
    private LocalDate expiryDate;
    private BigDecimal qty;
    private Integer seq;
}
