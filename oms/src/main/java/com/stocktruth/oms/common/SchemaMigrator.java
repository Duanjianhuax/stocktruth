package com.stocktruth.oms.common;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * OMS 自写迁移器（与 erp/ 同栈同风格，但以「业务表是否存在」为初判，不设 schema_migrations 账本，
 * 以守 §10-3「OMS 5 张业务表」与 V001 逐字照做）。
 *
 * 启动时先探测域表（sales_order）是否已建：已建则视为已初始化并跳过；未建则按文件名顺序执行
 * db/schema/V*.sql。本期仅 V001 一个文件；若日后加 V002，需改为按文件存在性/版本列判定（届时可
 * 评估引入迁移账本，但那会改变表数，须同步更新验收口径）。
 */
@Slf4j
@Component
public class SchemaMigrator {

    private static final String PROBE_TABLE = "sales_order";
    private final DataSource dataSource;

    public SchemaMigrator(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @PostConstruct
    public void init() {
        migrate();
    }

    public synchronized void migrate() {
        try (Connection conn = dataSource.getConnection()) {
            if (tableExists(conn, PROBE_TABLE)) {
                log.info("oms schema already initialized ({} exists), skip", PROBE_TABLE);
                return;
            }
            for (String version : discoverVersions()) {
                log.info("apply {}", version);
                ScriptUtils.executeSqlScript(conn, new ByteArrayResource(readScript(version).getBytes(StandardCharsets.UTF_8)));
            }
        } catch (Exception e) {
            throw new IllegalStateException("oms schema migration failed", e);
        }
    }

    private boolean tableExists(Connection conn, String table) {
        try (var st = conn.createStatement()) {
            st.executeQuery("SELECT 1 FROM " + table + " WHERE 1=0");
            return true;
        } catch (Exception notExist) {
            return false;
        }
    }

    private List<String> discoverVersions() throws Exception {
        Resource[] resources = new PathMatchingResourcePatternResolver()
                .getResources("classpath:db/schema/V*.sql");
        List<String> names = new ArrayList<>();
        for (Resource r : resources) names.add(r.getFilename());
        names.sort(Comparator.naturalOrder());
        return names;
    }

    private String readScript(String filename) throws Exception {
        Resource r = new PathMatchingResourcePatternResolver()
                .getResource("classpath:db/schema/" + filename);
        try (InputStream in = r.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
