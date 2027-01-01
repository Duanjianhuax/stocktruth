package com.stocktruth.oms;

import com.stocktruth.oms.shop.Shop;
import com.stocktruth.oms.shop.ShopMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;

/** OMS 集成测试基类（与 erp 同构）：H2 内存库 + 每例清表。ERP 调用一律用 MockRestServiceServer。 */
@SpringBootTest
public abstract class AbstractIntegrationTest {

    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected ShopMapper shopMapper;

    @BeforeEach
    void cleanTables() {
        for (String t : new String[]{"handoff_call", "sales_order_line", "sales_order", "customer", "shop"}) {
            jdbc.execute("DELETE FROM " + t);
        }
    }

    protected Shop shop(String code, String channel) {
        Shop s = new Shop();
        s.setCode(code);
        s.setName("店-" + code);
        s.setChannel(channel);
        s.setEnabled(1);
        s.setCreatedAt(LocalDateTime.now());
        shopMapper.insert(s);
        return s;
    }
}
