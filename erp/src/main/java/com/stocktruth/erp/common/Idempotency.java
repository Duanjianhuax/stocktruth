package com.stocktruth.erp.common;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 幂等记录（落库）。scope + idem_key 唯一，命中后回放 response_json。 */
@Data
@TableName("idempotency")
public class Idempotency {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String scope;
    private String idemKey;
    private String requestHash;
    private String responseJson;
    private LocalDateTime createdAt;
}
