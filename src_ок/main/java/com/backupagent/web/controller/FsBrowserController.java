package com.backupagent.web.controller;

import com.backupagent.service.AllowedRootsService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.FileSystemUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@PreAuthorize("hasRole('ADMIN')")
public class FsBrowserController {

    private final AllowedRootsService allowedRootsService;

    public FsBrowserController(AllowedRootsService allowedRootsService) {
        this.allowedRootsService = allowedRootsService;
    }

    @GetMapping("/api/fs/roots")
    public ResponseEntity<?> roots() {
        return ResponseEntity.ok(allowedRootsService.getAllowedRoots());
    }

    @GetMapping("/api/fs/list")
    public ResponseEntity<?> list(@RequestParam String path) {
        try {
            Path p = safePath(path);
            if (!Files.isDirectory(p)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Not a directory"));
            }
            List<Map<String, Object>> items = Files.list(p)
                    .sorted()
                    .map(f -> Map.<String, Object>of(
                            "name", f.getFileName().toString(),
                            "directory", Files.isDirectory(f),
                            "path", f.toAbsolutePath().toString()
                    ))
                    .collect(Collectors.toList());
            return ResponseEntity.ok(items);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/api/fs/validate")
    public ResponseEntity<?> validate(@RequestBody Map<String, String> body) {
        try {
            String path = body.get("path");
            Path p = safePath(path);
            if (Files.isDirectory(p) && Files.isReadable(p)) {
                return ResponseEntity.ok(Map.of("valid", true));
            }
            return ResponseEntity.badRequest().body(Map.of("valid", false, "error", "Not readable directory"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("valid", false, "error", e.getMessage()));
        }
    }

    private Path safePath(String input) throws IOException {
        if (input == null || input.isBlank()) throw new IOException("Empty path");
        Path candidate = Paths.get(input).toAbsolutePath().normalize();
        for (String root : allowedRootsService.getAllowedRoots()) {
            Path allowed = Paths.get(root).toAbsolutePath().normalize();
            if (candidate.startsWith(allowed)) {
                if (Files.exists(candidate) && Files.isReadable(candidate)) {
                    return candidate;
                } else {
                    throw new IOException("Path not accessible");
                }
            }
        }
        throw new IOException("Path outside allowed roots");
    }
}
