package com.backupagent;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.system.ApplicationHome;

@SpringBootApplication
public class BackupAgentApplication {

    private static final Logger log = LoggerFactory.getLogger(BackupAgentApplication.class);

    public static void main(String[] args) {
        String dbUrl = resolveH2Url();
        setSystemPaths();
        Map<String, Object> defaults = new HashMap<>();
        defaults.put("spring.datasource.url", dbUrl);
        defaults.put("spring.datasource.username", "sa");
        defaults.put("spring.datasource.password", "");
        defaults.put("spring.flyway.url", dbUrl);
        defaults.put("spring.flyway.user", "sa");
        defaults.put("spring.flyway.password", "");

        log.info("Starting BackupAgent with DB {}", dbUrl);

        new SpringApplicationBuilder(BackupAgentApplication.class)
                .properties(defaults)
                .build()
                .run(args);
    }

    private static String resolveH2Url() {
        ApplicationHome home = new ApplicationHome(BackupAgentApplication.class);
        File source = home.getSource();
        File jarDir = (source != null && source.getParentFile() != null)
                ? source.getParentFile()
                : new File(".").getAbsoluteFile();
        String path = new File(jarDir, "appdb").getAbsolutePath();
        // AUTO_SERVER disabled to avoid opening a TCP server (blocked in restricted environments).
        return "jdbc:h2:file:" + path + ";AUTO_SERVER=FALSE;MODE=Oracle";
    }

    private static void setSystemPaths() {
        ApplicationHome home = new ApplicationHome(BackupAgentApplication.class);
        File source = home.getSource();
        File jarDir = (source != null && source.getParentFile() != null)
                ? source.getParentFile()
                : new File(".").getAbsoluteFile();
        System.setProperty("APP_HOME", jarDir.getAbsolutePath());
        System.setProperty("LOG_PATH", new File(jarDir, "logs").getAbsolutePath());
    }
}
