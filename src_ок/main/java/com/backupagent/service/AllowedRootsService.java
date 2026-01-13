package com.backupagent.service;

import com.backupagent.config.FsBrowserProperties;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class AllowedRootsService {

    public static final String KEY = "fs.allowed_roots";

    private final AppSettingService appSettingService;
    private final FsBrowserProperties fallback;

    public AllowedRootsService(AppSettingService appSettingService, FsBrowserProperties fallback) {
        this.appSettingService = appSettingService;
        this.fallback = fallback;
    }

    public List<String> getAllowedRoots() {
        List<String> fromDb = appSettingService.get(KEY)
                .map(this::parseRoots)
                .orElse(Collections.emptyList());

        if (!fromDb.isEmpty()) return fromDb;

        return (fallback.getAllowedRoots() == null) ? List.of() : new ArrayList<>(fallback.getAllowedRoots());
    }

    public String getAllowedRootsText() {
        return String.join("\n", getAllowedRoots());
    }

    public void setAllowedRootsText(String rootsText) {
        List<String> roots = parseRoots(rootsText);
        // store normalized as newline-separated
        appSettingService.put(KEY, String.join("\n", roots));
    }

    private List<String> parseRoots(String txt) {
        if (txt == null) return List.of();
        // support newline or comma separated
        String normalized = txt.replace(",", "\n");
        List<String> roots = Arrays.stream(normalized.split("\\r?\\n"))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .map(this::normalizeAbsolute)
                .distinct()
                .collect(Collectors.toList());
        return roots;
    }

    private String normalizeAbsolute(String p) {
        try {
            Path path = Paths.get(p).toAbsolutePath().normalize();
            return path.toString();
        } catch (Exception e) {
            // keep as-is if cannot normalize
            return p;
        }
    }
}
