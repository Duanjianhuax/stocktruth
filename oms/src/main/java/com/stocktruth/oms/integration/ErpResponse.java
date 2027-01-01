package com.stocktruth.oms.integration;

/** ERP 调用的原始结果。statusCode 为 null 表示连不上/超时（unreachable=true）。 */
public record ErpResponse(Integer statusCode, String body, int costMs, boolean unreachable) {
    public boolean ok() {
        return statusCode != null && statusCode >= 200 && statusCode < 300;
    }
}
