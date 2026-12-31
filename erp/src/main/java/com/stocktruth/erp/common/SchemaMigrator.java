package com.stocktruth.erp.common;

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
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 极简迁移器：启动时按文件名顺序执行 db/schema/V*.sql，已执行版本跳过。
 * 第一次运行时 schema_migrations 尚不存在，需先建表再读历史。
 */
@Slf4j
@Component
public class SchemaMigrator {

    private final DataSource dataSource;
    private int statementsExecutedLastRun = 0;

    public SchemaMigrator(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @PostConstruct
    public void init() {
        migrate();
    }

    public synchronized void migrate() {
        int executed = 0;
        try (Connection conn = dataSource.getConnection()) {
            Set<String> applied = loadApplied(conn);
            for (String version : discoverVersions()) {
                if (applied.contains(version)) {
                    log.info("skip {} (already applied)", version);
                    continue;
                }
                log.info("apply {}", version);
                executed += executeSql(conn, readScript(version));
                recordApplied(conn, version);
            }
        } catch (Exception e) {
            throw new IllegalStateException("schema migration failed", e);
        }
        statementsExecutedLastRun = executed;
    }

    /** 最近一次 migrate() 实际执行的 DDL 语句数（用于 no-op 断言）。 */
    public int getStatementsExecutedLastRun() {
        return statementsExecutedLastRun;
    }

    /** 首次运行时 schema_migrations 尚不存在；由 V001 负责建表，此方法返回空集。 */
    private Set<String> loadApplied(Connection conn) {
        Set<String> set = new HashSet<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT version FROM schema_migrations")) {
            while (rs.next()) set.add(rs.getString(1));
        } catch (Exception notYetCreated) {
            log.info("schema_migrations absent, treat as first run");
        }
        return set;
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

    private int executeSql(Connection conn, String script) throws Exception {
        int statements = countStatements(script);
        ScriptUtils.executeSqlScript(conn, new ByteArrayResource(script.getBytes(StandardCharsets.UTF_8)));
        return statements;
    }

    private int countStatements(String script) {
        int cnt = 0;
        for (String part : script.split(";")) {
            if (!part.trim().isEmpty()) cnt++;
        }
        return cnt;
    }

    private void recordApplied(Connection conn, String version) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO schema_migrations(version, applied_at) VALUES (?,?)")) {
            ps.setString(1, version);
            ps.setObject(2, LocalDateTime.now());
            ps.executeUpdate();
        }
    }
}
