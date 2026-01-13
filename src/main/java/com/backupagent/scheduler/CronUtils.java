package com.backupagent.scheduler;

import org.springframework.scheduling.support.CronExpression;

public final class CronUtils {

    private CronUtils() {}

    /**
     * Accepts either 5-field cron (min hour day month dow) or 6-field cron (sec min hour day month dow).
     * Returns normalized 6-field cron. Throws IllegalArgumentException if invalid.
     */
    public static String normalizeAndValidate(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isBlank()) return null;

        String[] parts = trimmed.split("\\s+");
        String normalized;
        if (parts.length == 5) {
            normalized = "0 " + trimmed;
        } else if (parts.length == 6) {
            normalized = trimmed;
        } else {
            throw new IllegalArgumentException("Cron must have 5 or 6 fields (you gave " + parts.length + ")");
        }

        // Validate parse
        CronExpression.parse(normalized);
        return normalized;
    }
}
