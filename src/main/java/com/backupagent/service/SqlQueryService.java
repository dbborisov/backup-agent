package com.backupagent.service;

import com.backupagent.domain.OracleProfileEntity;
import com.backupagent.repository.OracleProfileRepository;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class SqlQueryService {

    private static final Logger log = LoggerFactory.getLogger(SqlQueryService.class);
    private static final Pattern SELECT_ONLY = Pattern.compile("(?is)^\\s*(--.*\\R|/\\*.*?\\*/\\s*)*select\\b");
    private final DataSource h2DataSource;
    private final OracleProfileRepository oracleProfileRepository;
    private final List<DataSource> tempDataSources = new ArrayList<>();

    public SqlQueryService(DataSource h2DataSource, OracleProfileRepository oracleProfileRepository) {
        this.h2DataSource = h2DataSource;
        this.oracleProfileRepository = oracleProfileRepository;
    }

    public DataSource getH2() {
        return h2DataSource;
    }

    public Optional<DataSource> getExternal(Long profileId) {
        return oracleProfileRepository.findById(profileId).map(this::toDataSource);
    }

    public List<String> listSchemas(DataSource dataSource) {
        List<String> result = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
             ResultSet rs = c.getMetaData().getSchemas()) {
            while (rs.next()) {
                result.add(rs.getString("TABLE_SCHEM"));
            }
            result.sort((a, b) -> {
                if ("PUBLIC".equalsIgnoreCase(a)) return -1;
                if ("PUBLIC".equalsIgnoreCase(b)) return 1;
                if ("INFORMATION_SCHEMA".equalsIgnoreCase(a)) return 1;
                if ("INFORMATION_SCHEMA".equalsIgnoreCase(b)) return -1;
                return a.compareToIgnoreCase(b);
            });
        } catch (SQLException e) {
            log.warn("listSchemas failed: {}", e.getMessage());
        }
        return result;
    }

    public List<String> listTables(DataSource dataSource, String schema) {
        List<String> result = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
             ResultSet rs = prepareMetaTables(c, schema)) {
            while (rs.next()) {
                result.add(rs.getString("TABLE_NAME"));
            }
        } catch (SQLException e) {
            log.warn("listTables failed: {}", e.getMessage());
        }
        return result;
    }

    public List<Map<String, Object>> getColumns(DataSource dataSource, String schema, String table) {
        List<Map<String, Object>> columns = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
             ResultSet rs = c.getMetaData().getColumns(null, schema, table, "%")) {
            setSchema(c, schema);
            while (rs.next()) {
                Map<String, Object> col = new HashMap<>();
                col.put("name", rs.getString("COLUMN_NAME"));
                col.put("type", rs.getString("TYPE_NAME"));
                col.put("size", rs.getInt("COLUMN_SIZE"));
                col.put("nullable", rs.getInt("NULLABLE") == DatabaseMetaData.columnNullable);
                columns.add(col);
            }
        } catch (SQLException e) {
            log.warn("getColumns failed: {}", e.getMessage());
        }
        return columns;
    }

    public long countRows(DataSource dataSource, String schema, String table) {
        String qualified = (schema != null && !schema.isBlank()) ? schema + "." + table : table;
        try {
            return new JdbcTemplate(dataSource).queryForObject("select count(*) from " + qualified, Long.class);
        } catch (Exception e) {
            log.warn("countRows failed: {}", e.getMessage());
            return -1;
        }
    }

    public QueryResult runQuery(DataSource dataSource, String schema, String sql, boolean allowWrite) {
        String trimmed = sql == null ? "" : sql.trim();
        if (!allowWrite && !SELECT_ONLY.matcher(trimmed).find()) {
            return QueryResult.error("Only SELECT is allowed unless 'allow write' is enabled. SQL=" + trimmed);
        }
        try (Connection conn = dataSource.getConnection();
             Statement st = conn.createStatement()) {
            setSchema(conn, schema);
            st.setMaxRows(200);
            boolean hasResult = st.execute(sql);
            if (!hasResult) {
                return QueryResult.okUpdate(st.getUpdateCount());
            }
            try (ResultSet rs = st.getResultSet()) {
                return QueryResult.fromResultSet(rs);
            }
        } catch (Exception e) {
            log.warn("Query failed: {}", e.getMessage());
            return QueryResult.error(e.toString());
        }
    }

    private DataSource toDataSource(OracleProfileEntity profile) {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setUrl(profile.getJdbcUrl());
        ds.setUsername(profile.getUsername());
        ds.setPassword(profile.getPassword());
        ds.setDriverClassName("oracle.jdbc.OracleDriver");
        tempDataSources.add(ds);
        return ds;
    }

    @PreDestroy
    public void cleanup() {
        tempDataSources.clear();
    }

    private void setSchema(Connection conn, String schema) {
        try {
            if (schema != null && !schema.isBlank()) {
                conn.setSchema(schema);
            }
        } catch (Exception e) {
            log.debug("setSchema ignored: {}", e.getMessage());
        }
    }

    private ResultSet prepareMetaTables(Connection c, String schema) throws SQLException {
        setSchema(c, schema);
        return c.getMetaData().getTables(null, schema, "%", new String[]{"TABLE"});
    }

    public record QueryResult(boolean success, String message, List<String> columns, List<List<Object>> rows, Integer updateCount) {
        public static QueryResult error(String msg) {
            return new QueryResult(false, msg, List.of(), List.of(), null);
        }

        public static QueryResult okUpdate(int count) {
            return new QueryResult(true, "Updated " + count + " rows", List.of(), List.of(), count);
        }

        public static QueryResult fromResultSet(ResultSet rs) throws SQLException {
            List<String> cols = new ArrayList<>();
            int colCount = rs.getMetaData().getColumnCount();
            for (int i = 1; i <= colCount; i++) {
                cols.add(rs.getMetaData().getColumnLabel(i));
            }
            List<List<Object>> rows = new ArrayList<>();
            while (rs.next() && rows.size() < 200) {
                List<Object> row = new ArrayList<>();
                for (int i = 1; i <= colCount; i++) {
                    row.add(rs.getObject(i));
                }
                rows.add(row);
            }
            return new QueryResult(true, "OK", cols, rows, null);
        }
    }
}
