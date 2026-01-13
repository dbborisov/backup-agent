package com.backupagent.config;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.springframework.boot.system.ApplicationHome;
import org.springframework.stereotype.Component;

/**
 * Determines the directory of the running jar (or classes folder in dev).
 * This path is used for the co-located H2 database and any on-disk artifacts.
 */
@Component
public class AppHome {

    private final Path appHome;

    public AppHome() {
        ApplicationHome applicationHome = new ApplicationHome();
        File source = applicationHome.getSource();
        if (source != null && source.getParentFile() != null) {
            this.appHome = source.getParentFile().toPath().toAbsolutePath().normalize();
        } else {
            this.appHome = Paths.get(".").toAbsolutePath().normalize();
        }
    }

    public Path getPath() {
        return appHome;
    }

    public Path resolve(String child) {
        return appHome.resolve(child);
    }
}
