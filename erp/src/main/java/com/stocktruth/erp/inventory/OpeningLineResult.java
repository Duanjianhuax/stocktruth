package com.stocktruth.erp.inventory;

import java.math.BigDecimal;

public record OpeningLineResult(Long inventoryId, Long ledgerId, String status, BigDecimal qtyOnHand) {}
