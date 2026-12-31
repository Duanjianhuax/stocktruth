package com.stocktruth.erp.purchase;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 入库单。单号 RK。状态 PENDING_QC / QC_DONE / CANCELLED。 */
@Data
@TableName("receipt")
public class Receipt {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private Long orderId;
    private Long asnId;
    private Long warehouseId;
    private String status;
    private String receivedBy;
    private LocalDateTime createdAt;
    private LocalDateTime qcAt;
    private Integer version;
}
