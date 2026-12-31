package com.stocktruth.erp.common;

import lombok.Getter;

@Getter
public class BizException extends RuntimeException {
    private final String code;
    private final int httpStatus;

    public BizException(String code, int httpStatus, String message) {
        super(message);
        this.code = code;
        this.httpStatus = httpStatus;
    }
}
