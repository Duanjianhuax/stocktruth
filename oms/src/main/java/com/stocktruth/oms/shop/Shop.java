package com.stocktruth.oms.shop;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 店铺主数据。channel 为平台来源标识（TAOBAO/DOUYIN/YOUZAN/MANUAL），B2B 部分不含库存数字。 */
@Data
@TableName("shop")
public class Shop {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    private String channel;
    private Integer enabled;
    private LocalDateTime createdAt;
}
