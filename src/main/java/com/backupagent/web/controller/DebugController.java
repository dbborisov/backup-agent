package com.backupagent.web.controller;

import com.backupagent.config.AppHome;
import com.backupagent.domain.OracleProfileEntity;
import com.backupagent.domain.SftpProfileEntity;
import com.backupagent.repository.OracleProfileRepository;
import com.backupagent.repository.SftpProfileRepository;
import org.apache.commons.io.input.ReversedLinesFileReader;
import org.springframework.core.env.Environment;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/admin")
@PreAuthorize("hasRole('ADMIN')")
public class DebugController {

    private final Environment environment;
    private final AppHome appHome;
    private final SftpProfileRepository sftpProfileRepository;
    private final OracleProfileRepository oracleProfileRepository;

    public DebugController(Environment environment,
                           AppHome appHome,
                           SftpProfileRepository sftpProfileRepository,
                           OracleProfileRepository oracleProfileRepository) {
        this.environment = environment;
        this.appHome = appHome;
        this.sftpProfileRepository = sftpProfileRepository;
        this.oracleProfileRepository = oracleProfileRepository;
    }

    @GetMapping("/debug")
    public String debug(Model model) {
        model.addAttribute("version", environment.getProperty("app.version", "0.1.0-SNAPSHOT"));
        model.addAttribute("profiles", environment.getActiveProfiles());
        model.addAttribute("logTail", readLastLines(new File(appHome.resolve("logs/backup-agent.log").toString()), 200));
        model.addAttribute("configSummary", summarizeConfig());
        return "debug";
    }

    private List<String> readLastLines(File file, int max) {
        List<String> lines = new ArrayList<>();
        if (!file.exists()) {
            lines.add("(log file not found)");
            return lines;
        }
        try (ReversedLinesFileReader reader = new ReversedLinesFileReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null && lines.size() < max) {
                lines.add(line);
            }
        } catch (Exception e) {
            lines.add("Failed to read log file: " + e.getMessage());
        }
        return lines;
    }

    private Map<String, Object> summarizeConfig() {
        Map<String, Object> cfg = new HashMap<>();
        List<Map<String, Object>> sftp = new ArrayList<>();
        for (SftpProfileEntity p : sftpProfileRepository.findAll()) {
            Map<String, Object> m = new HashMap<>();
            m.put("name", p.getName());
            m.put("host", p.getHost());
            m.put("port", p.getPort());
            sftp.add(m);
        }
        List<Map<String, Object>> oracle = new ArrayList<>();
        for (OracleProfileEntity p : oracleProfileRepository.findAll()) {
            Map<String, Object> m = new HashMap<>();
            m.put("name", p.getName());
            m.put("url", p.getJdbcUrl());
            oracle.add(m);
        }
        cfg.put("sftpProfiles", sftp);
        cfg.put("oracleProfiles", oracle);
        return cfg;
    }
}
