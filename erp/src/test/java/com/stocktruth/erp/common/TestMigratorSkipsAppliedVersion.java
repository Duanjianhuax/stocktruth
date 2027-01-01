package com.stocktruth.erp.common;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class TestMigratorSkipsAppliedVersion {

    @Autowired SchemaMigrator migrator;
    @Autowired JdbcTemplate jdbc;

    @Test
    void skipsAppliedVersion() {
        // 启动时已跑过；P4 后 schema_migrations 应有且只有 V001/V002/V003/V004
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM schema_migrations", Integer.class);
        assertThat(count).isEqualTo(4);
        for (String v : new String[]{"V001__p1_init.sql", "V002__p2_purchase.sql",
                "V003__p3_reservation.sql", "V004__p4_shipment.sql"}) {
            Integer hit = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM schema_migrations WHERE version=?", Integer.class, v);
            assertThat(hit).as(v).isEqualTo(1);
        }

        // 再跑一次迁移：应完全跳过，DDL 执行数 = 0（V004 已 applied，不重跑）
        migrator.migrate();
        assertThat(migrator.getStatementsExecutedLastRun()).isZero();

        Integer countAfter = jdbc.queryForObject("SELECT COUNT(*) FROM schema_migrations", Integer.class);
        assertThat(countAfter).isEqualTo(4);
    }
}
