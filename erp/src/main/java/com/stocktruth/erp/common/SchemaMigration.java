package com.stocktruth.erp.common;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("schema_migrations")
public class SchemaMigration {
    @TableId(type = IdType.INPUT)
    private String version;
    private LocalDateTime appliedAt;
}
