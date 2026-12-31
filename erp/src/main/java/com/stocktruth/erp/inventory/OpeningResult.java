package com.stocktruth.erp.inventory;

import java.util.List;

public record OpeningResult(String bizNo, List<OpeningLineResult> lines) {}
