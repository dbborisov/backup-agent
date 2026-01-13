package com.backupagent.service;

import com.backupagent.domain.step.StepType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class PipelineValidator {

    private final ObjectMapper objectMapper = new ObjectMapper();

    public List<String> validate(List<StepSpec> steps) {
        List<String> errors = new ArrayList<>();
        boolean hasArchive = false;
        boolean hasDownload = false;

        for (StepSpec step : steps) {
            switch (step.type()) {
                case ARCHIVE -> hasArchive = true;
                case SFTP_UPLOAD -> {
                    if (!hasArchive) {
                        errors.add("SFTP_UPLOAD requires an ARCHIVE step before it.");
                    }
                }
                case SFTP_DOWNLOAD -> {
                    hasDownload = true;
                    String selector = readJsonField(step.paramsJson(), "selector");
                    if ("SAME_AS_UPLOADED".equalsIgnoreCase(selector) && !hasArchive) {
                        errors.add("SFTP_DOWNLOAD with selector SAME_AS_UPLOADED requires prior ARCHIVE (and usually UPLOAD).");
                    }
                }
                case ORACLE_STORE -> {
                    String source = readJsonField(step.paramsJson(), "source");
                    if ("DOWNLOADED_FILE".equalsIgnoreCase(source) && !hasDownload) {
                        errors.add("ORACLE_STORE with source DOWNLOADED_FILE requires SFTP_DOWNLOAD before it.");
                    }
                }
                default -> {
                }
            }
        }
        return errors;
    }

    private String readJsonField(String json, String field) {
        if (json == null || json.isBlank()) return null;
        try {
            JsonNode node = objectMapper.readTree(json);
            JsonNode val = node.get(field);
            if (val != null && val.isTextual()) {
                return val.asText();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public record StepSpec(StepType type, String paramsJson) {}
}
