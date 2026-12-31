package com.stocktruth.erp.common;

import lombok.Data;

@Data
public class DocSeq {
    private String docType;
    private String day;
    private Integer nextVal;
}
