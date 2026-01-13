package com.backupagent.engine;

import com.backupagent.domain.ArtifactEntity;
import com.backupagent.domain.ProcedureEntity;
import com.backupagent.domain.RunEntity;

import java.nio.file.Path;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

/**
 * In-memory context for a single run execution.
 */
public class ExecutionContext {

    private final ProcedureEntity procedure;
    private final RunEntity run;
    private final Path appHome;
    private final Path workDir;
    private final ZoneId zoneId;

    private String artifactName;
    private ArtifactEntity primaryArtifact;

    private final Map<String, Object> bag = new HashMap<>();

    public ExecutionContext(ProcedureEntity procedure, RunEntity run, Path appHome, Path workDir, ZoneId zoneId) {
        this.procedure = procedure;
        this.run = run;
        this.appHome = appHome;
        this.workDir = workDir;
        this.zoneId = zoneId;
    }

    public ProcedureEntity getProcedure() {
        return procedure;
    }

    public RunEntity getRun() {
        return run;
    }

    public Path getAppHome() {
        return appHome;
    }

    public Path getWorkDir() {
        return workDir;
    }

    public ZoneId getZoneId() {
        return zoneId;
    }

    public String getArtifactName() {
        return artifactName;
    }

    public void setArtifactName(String artifactName) {
        this.artifactName = artifactName;
    }

    public ArtifactEntity getPrimaryArtifact() {
        return primaryArtifact;
    }

    public void setPrimaryArtifact(ArtifactEntity primaryArtifact) {
        this.primaryArtifact = primaryArtifact;
    }

    public Map<String, Object> bag() {
        return bag;
    }
}
