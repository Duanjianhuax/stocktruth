package com.stocktruth.erp;

import com.stocktruth.erp.masterdata.Batch;
import com.stocktruth.erp.masterdata.MasterDataService;
import com.stocktruth.erp.masterdata.Sku;
import com.stocktruth.erp.masterdata.Warehouse;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;

@SpringBootTest
public abstract class AbstractIntegrationTest {

    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected MasterDataService masterData;

    @BeforeEach
    void cleanTables() {
        for (String t : new String[]{
                "shipment_line", "shipment",
                "reservation_line", "reservation",
                "idempotency", "receipt_line", "receipt", "asn_line", "asn",
                "purchase_order_line", "purchase_order",
                "purchase_requisition_line", "purchase_requisition", "supplier",
                "stocktake_line", "stocktake", "inventory_ledger", "inventory",
                "batch", "sku", "warehouse", "doc_seq"}) {
            jdbc.execute("DELETE FROM " + t);
        }
    }

    protected Warehouse wh(String code) {
        return masterData.createWarehouse(code, "仓-" + code);
    }

    protected Sku sku(String code) {
        return masterData.createSku(code, "商品-" + code, "规格", "箱", 365);
    }

    protected Batch batch(Long skuId, String no, LocalDate prod, LocalDate exp) {
        return masterData.createBatch(skuId, no, prod, exp);
    }

    protected Batch futureBatch(Long skuId, String no) {
        LocalDate exp = LocalDate.now().plusDays(180);
        return masterData.createBatch(skuId, no, exp.minusDays(30), exp);
    }
}
