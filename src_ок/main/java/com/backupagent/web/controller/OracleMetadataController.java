package com.backupagent.web.controller;

import com.backupagent.domain.OracleProfileEntity;
import com.backupagent.repository.OracleProfileRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@RestController
@RequestMapping("/api/oracle/meta")
public class OracleMetadataController {

    private final OracleProfileRepository oracleProfileRepository;

    public OracleMetadataController(OracleProfileRepository oracleProfileRepository) {
        this.oracleProfileRepository = oracleProfileRepository;
    }

    @GetMapping("/tables")
    public List<String> tables(@RequestParam("profile") String profileName,
                               @RequestParam(value = "schema", required = false) String schema) throws Exception {
        OracleProfileEntity p = oracleProfileRepository.findByName(profileName)
                .orElseThrow(() -> new IllegalArgumentException("Oracle profile not found: " + profileName));

        try (Connection c = dataSource(p).getConnection()) {
            DatabaseMetaData md = c.getMetaData();
            String schemaPattern = (schema == null || schema.isBlank()) ? c.getSchema() : schema;
            List<String> out = new ArrayList<>();
            try (ResultSet rs = md.getTables(null, schemaPattern, "%", new String[]{"TABLE", "VIEW"})) {
                while (rs.next()) {
                    String name = rs.getString("TABLE_NAME");
                    if (name != null) out.add(name);
                }
            }
            out.sort(String.CASE_INSENSITIVE_ORDER);
            return out;
        }
    }

    public static class Col {
        public String name;
        public String type;
        public boolean required;
        public String defaultValue;
        public Integer size;
    }

    @GetMapping("/columns")
    public List<Col> columns(@RequestParam("profile") String profileName,
                             @RequestParam(value = "schema", required = false) String schema,
                             @RequestParam("table") String table) throws Exception {
        OracleProfileEntity p = oracleProfileRepository.findByName(profileName)
                .orElseThrow(() -> new IllegalArgumentException("Oracle profile not found: " + profileName));

        try (Connection c = dataSource(p).getConnection()) {
            DatabaseMetaData md = c.getMetaData();
            String schemaPattern = (schema == null || schema.isBlank()) ? c.getSchema() : schema;
            List<Col> out = new ArrayList<>();
            try (ResultSet rs = md.getColumns(null, schemaPattern, table, "%")) {
                while (rs.next()) {
                    Col col = new Col();
                    col.name = rs.getString("COLUMN_NAME");
                    col.type = rs.getString("TYPE_NAME");
                    int nullable = rs.getInt("NULLABLE");
                    col.defaultValue = rs.getString("COLUMN_DEF");
                    col.size = rs.getInt("COLUMN_SIZE");
                    col.required = (nullable == DatabaseMetaData.columnNoNulls) && (col.defaultValue == null || col.defaultValue.isBlank());
                    out.add(col);
                }
            }
            out.sort(Comparator.comparing(a -> a.name == null ? "" : a.name));
            return out;
        }
    }

    private DataSource dataSource(OracleProfileEntity p) {
        DriverManagerDataSource ds = new DriverManagerDataSource();   
        ds.setUrl(p.getJdbcUrl());
        ds.setUsername(p.getUsername());
        ds.setPassword(p.getPassword());
        return ds;
    }
}
