package com.backupagent.engine;

import com.backupagent.config.AppHome;
import com.backupagent.domain.RunEntity;
import com.backupagent.domain.RunLogEntity;
import com.backupagent.domain.step.StepType;
import com.backupagent.repository.RunLogRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

/**
 * Persists step logs to H2 (run_log) and also appends to a per-run file under ./runs.
 */
@Component
public class RunLogger {

    private static final Logger log = LoggerFactory.getLogger(RunLogger.class);
    private final RunLogRepository runLogRepository;
    private final AppHome appHome;

    public RunLogger(RunLogRepository runLogRepository, AppHome appHome) {
        this.runLogRepository = runLogRepository;
        this.appHome = appHome;
    }

    public void info(RunEntity run, StepType stepType, Integer stepOrd, String message) {
        write(run, stepType, stepOrd, "INFO", message, null);
    }

    public void warn(RunEntity run, StepType stepType, Integer stepOrd, String message) {
        write(run, stepType, stepOrd, "WARN", message, null);
    }

    public void error(RunEntity run, StepType stepType, Integer stepOrd, String message, Throwable t) {
        write(run, stepType, stepOrd, "ERROR", message, t);
    }

    public void write(RunEntity run, StepType stepType, Integer stepOrd, String level, String message, Throwable t) {
        try {
            RunLogEntity e = new RunLogEntity();
            e.setRun(run);
            e.setLoggedAt(Instant.now());
            e.setStepType(stepType);
            e.setStepOrd(stepOrd);
            e.setLevel(level);
            e.setMessage(message);
            if (t != null) {
                StringWriter sw = new StringWriter();
                t.printStackTrace(new PrintWriter(sw));
                e.setStacktrace(sw.toString());
            }
            runLogRepository.save(e);
        } catch (Exception ex) {
            // keep going even if DB logging fails
            log.warn("Failed to persist run log entry", ex);
        }

        // app log
        switch (level) {
            case "ERROR" -> log.error("[run:{}] {}", run.getId(), message, t);
            case "WARN" -> log.warn("[run:{}] {}", run.getId(), message);
            default -> log.info("[run:{}] {}", run.getId(), message);
        }

        // file log
        try {
        Path runsDir = appHome.resolve("runs");
            Files.createDirectories(runsDir);
            Path file = runsDir.resolve("run-" + run.getId() + ".log");
            String line = Instant.now() + " [" + level + "] " + (stepType != null ? stepType.name() : "-") + (stepOrd != null ? "#" + stepOrd : "") + " - " + message + "\n";
            Files.writeString(file, line, StandardCharsets.UTF_8, Files.exists(file)
                    ? java.nio.file.StandardOpenOption.APPEND
                    : java.nio.file.StandardOpenOption.CREATE);
            if (t != null) {
                StringWriter sw = new StringWriter();
                t.printStackTrace(new PrintWriter(sw));
                Files.writeString(file, sw + "\n", StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.APPEND);
            }
        } catch (Exception ex) {
            log.warn("Failed to append to run log file", ex);
        }
    }
}
