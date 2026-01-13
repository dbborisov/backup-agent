package com.backupagent.web.controller;

import com.backupagent.repository.OracleProfileRepository;
import com.backupagent.service.SqlQueryService;
import com.backupagent.service.SqlQueryService.QueryResult;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import javax.sql.DataSource;
import java.util.List;
import java.util.Map;

@Controller
@PreAuthorize("hasRole('ADMIN')")
public class DbExplorerController {

    private final SqlQueryService sqlQueryService;
    private final OracleProfileRepository oracleProfileRepository;

    public DbExplorerController(SqlQueryService sqlQueryService, OracleProfileRepository oracleProfileRepository) {
        this.sqlQueryService = sqlQueryService;
        this.oracleProfileRepository = oracleProfileRepository;
    }

    @GetMapping("/db-explorer")
    public String explorer(@RequestParam(value = "ds", defaultValue = "h2") String ds,
                           @RequestParam(value = "schema", required = false) String schema,
                           @RequestParam(value = "table", required = false) String table,
                           Model model) {
        DataSource dataSource = resolveDataSource(ds, model);
        populateModel(ds, schema, table, dataSource, model, null, true);
        return "db-explorer";
    }

    @PostMapping("/db-explorer/run")
    public String run(@ModelAttribute("form") QueryForm form, BindingResult bindingResult, Model model) {
        DataSource dataSource = resolveDataSource(form.getDs(), model);
        QueryResult result = null;
        if (!bindingResult.hasErrors()) {
            result = sqlQueryService.runQuery(dataSource, normalizeSchema(form.getSchema()), form.getSql(), form.isAllowWrite());
        }
        populateModel(form.getDs(), form.getSchema(), form.getTable(), dataSource, model, result, false);
        model.addAttribute("form", form);
        return "db-explorer";
    }

    private void populateModel(String ds, String schema, String table, DataSource dataSource, Model model, QueryResult result, boolean autoQuery) {
        String effectiveSchema = normalizeSchema(schema);
        List<String> schemas = sqlQueryService.listSchemas(dataSource);
        List<String> tables = sqlQueryService.listTables(dataSource, effectiveSchema);
        List<Map<String, Object>> columns = table != null ? sqlQueryService.getColumns(dataSource, effectiveSchema, table) : List.of();
        long rowCount = (table != null && !table.isBlank()) ? sqlQueryService.countRows(dataSource, effectiveSchema, table) : -1;
        if (result == null && autoQuery && table != null && !table.isBlank()) {
            String qualified = effectiveSchema + "." + table;
            String sql = "select * from " + qualified + " fetch first 200 rows only";
            result = sqlQueryService.runQuery(dataSource, effectiveSchema, sql, false);
            QueryForm form = new QueryForm();
            form.setDs(ds);
            form.setSchema(effectiveSchema);
            form.setTable(table);
            form.setSql(sql);
            model.addAttribute("form", form);
        }
        model.addAttribute("ds", ds);
        model.addAttribute("schemas", schemas);
        model.addAttribute("tables", tables);
        model.addAttribute("columns", columns);
        model.addAttribute("rowCount", rowCount);
        model.addAttribute("result", result);
        model.addAttribute("oracleProfiles", oracleProfileRepository.findAll());
        if (!model.containsAttribute("form")) {
            QueryForm form = new QueryForm();
            form.setDs(ds);
            form.setSchema(effectiveSchema);
            form.setTable(table);
            model.addAttribute("form", form);
        }
        addDebugInfo(model, dataSource, effectiveSchema);
    }

    private DataSource resolveDataSource(String ds, Model model) {
        if (ds != null && ds.startsWith("oracle-")) {
            Long id = Long.parseLong(ds.replace("oracle-", ""));
            return sqlQueryService.getExternal(id).orElse(sqlQueryService.getH2());
        }
        return sqlQueryService.getH2();
    }

    private String normalizeSchema(String schema) {
        if (schema == null || schema.isBlank()) {
            return "PUBLIC";
        }
        return schema;
    }

    private void addDebugInfo(Model model, DataSource dataSource, String schema) {
        try (java.sql.Connection c = dataSource.getConnection()) {
            model.addAttribute("debugUrl", c.getMetaData().getURL());
            model.addAttribute("debugUser", c.getMetaData().getUserName());
            model.addAttribute("debugSchema", schema);
        } catch (Exception ignored) {
        }
    }

    public static class QueryForm {
        @NotBlank
        private String ds = "h2";

        private String schema;
        private String table;

        @NotBlank
        private String sql = "select 1";

        private boolean allowWrite = false;

        public QueryForm() {
            this.schema = "PUBLIC";
        }

        public String getDs() {
            return ds;
        }

        public void setDs(String ds) {
            this.ds = ds;
        }

        public String getSchema() {
            return schema;
        }

        public void setSchema(String schema) {
            this.schema = schema;
        }

        public String getTable() {
            return table;
        }

        public void setTable(String table) {
            this.table = table;
        }

        public String getSql() {
            return sql;
        }

        public void setSql(String sql) {
            this.sql = sql;
        }

        public boolean isAllowWrite() {
            return allowWrite;
        }

        public void setAllowWrite(boolean allowWrite) {
            this.allowWrite = allowWrite;
        }
    }
}
