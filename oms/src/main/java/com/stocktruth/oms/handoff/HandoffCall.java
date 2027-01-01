package com.stocktruth.oms.handoff;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 跨系统调用留痕：每次 OMS↔ERP 调用一行。
 * (target, idem_key, attempt) 唯一；attempt 从 1 起，同一幂等键的人工重放递增。
 * response_code 拿不到响应时为 NULL（不填 0）。
 */
@Data
@TableName("handoff_call")
public class HandoffCall {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String orderNo;
    private String direction;
    private String target;
    private String method;
    private String path;
    private String idemKey;
    private Integer attempt;
    private String requestSha256;
    private Integer responseCode;
    private String responseSnippet;
    private String result;
    private String errorCode;
    private Integer costMs;
    private LocalDateTime createdAt;
}
