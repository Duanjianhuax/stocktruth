package com.stocktruth.erp.stocktake;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("stocktake")
public class Stocktake {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private Long warehouseId;
    private String status;
    private String remark;
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime confirmedAt;
    private Integer version;
}
