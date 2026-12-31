package com.stocktruth.erp.inventory;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** FEFO 选批的只读候选项：一条 AVAILABLE 台账行 + 其余量 + 批次效期。 */
@Data
public class FefoCandidate {
    private Long inventoryId;
    private Long batchId;
    private String batchNo;
    private BigDecimal avail;
    private Integer version;
    private LocalDate expiryDate;
}
