package com.stocktruth.erp.purchase;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 采购申请。单号 XQ。状态 DRAFT / SUBMITTED / CONVERTED / CANCELLED。 */
@Data
@TableName("purchase_requisition")
public class PurchaseRequisition {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private String status;
    private String applicant;
    private String remark;
    private LocalDateTime createdAt;
}
