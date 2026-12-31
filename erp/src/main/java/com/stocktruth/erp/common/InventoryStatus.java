package com.stocktruth.erp.common;

/** 库存状态。仅 AVAILABLE 参与可用量，其余一律不可售。 */
public enum InventoryStatus {
    AVAILABLE, PENDING_QC, LOCKED, DEFECTIVE, IN_TRANSIT, SCRAPPED;

    public static boolean isValid(String s) {
        for (InventoryStatus v : values()) if (v.name().equals(s)) return true;
        return false;
    }
}
