package com.stocktruth.oms.order;

import java.math.BigDecimal;

/** 建单请求行：skuId / qty / unitPrice。兼容 §5.2 内部 record。 */
public record LineReq(Long skuId, BigDecimal qty, BigDecimal unitPrice) {
}
