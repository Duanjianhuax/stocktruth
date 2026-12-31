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
        // 启动时已跑过；此时 schema_migrations 应有且只有 V001/V002/V003（P3 增量）
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM schema_migrations", Integer.class);
        assertThat(count).isEqualTo(3);
        Integer v1 = jdbc.queryForObject(
                "SELECT COUNT(*) FROM schema_migrations WHERE version='V001__p1_init.sql'", Integer.class);
        Integer v2 = jdbc.queryForObject(
                "SELECT COUNT(*) FROM schema_migrations WHERE version='V002__p2_purchase.sql'", Integer.class);
        Integer v3 = jdbc.queryForObject(
                "SELECT COUNT(*) FROM schema_migrations WHERE version='V003__p3_reservation.sql'", Integer.class);
        assertThat(v1).isEqualTo(1);
        assertThat(v2).isEqualTo(1);
        assertThat(v3).isEqualTo(1);

        // 再跑一次迁移：应完全跳过，DDL 执行数 = 0
        migrator.migrate();
        assertThat(migrator.getStatementsExecutedLastRun()).isZero();

        Integer countAfter = jdbc.queryForObject("SELECT COUNT(*) FROM schema_migrations", Integer.class);
        assertThat(countAfter).isEqualTo(3);
    }
}
