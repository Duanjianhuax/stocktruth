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
        // 启动时已跑过一次；此时 schema_migrations 应有且只有 V001
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM schema_migrations", Integer.class);
        assertThat(count).isEqualTo(1);
        String version = jdbc.queryForObject("SELECT version FROM schema_migrations", String.class);
        assertThat(version).isEqualTo("V001__p1_init.sql");

        // 再跑一次迁移：应完全跳过，DDL 执行数 = 0
        migrator.migrate();
        assertThat(migrator.getStatementsExecutedLastRun()).isZero();

        Integer countAfter = jdbc.queryForObject("SELECT COUNT(*) FROM schema_migrations", Integer.class);
        assertThat(countAfter).isEqualTo(1);
    }
}
