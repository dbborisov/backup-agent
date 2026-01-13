package com.backupagent.engine;

import com.backupagent.config.AppHome;
import com.backupagent.domain.*;
import com.backupagent.domain.step.StepType;
import com.backupagent.repository.*;
import com.backupagent.service.NamingService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.commons.codec.binary.Hex;
import org.apache.commons.io.FileUtils;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

import net.schmizz.sshj.SSHClient;

import net.schmizz.sshj.sftp.SFTPClient;
import net.schmizz.sshj.sftp.RemoteResourceInfo;
import net.schmizz.sshj.transport.verification.PromiscuousVerifier;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Real execution engine: runs a procedure pipeline and records Run/RunLog/Artifacts.
 *
 * Notes:
 * - This implementation is intentionally pragmatic and focused on running the configured pipeline.
 * - Each repository save() is its own transaction (no outer @Transactional) so logs remain even on failures.
 */
@Service
public class ProcedureExecutionService {

    private final AppHome appHome;
    private final ProcedureRepository procedureRepository;
    private final PipelineStepRepository pipelineStepRepository;
    private final RunRepository runRepository;
    private final ArtifactRepository artifactRepository;
    private final ProcessedRemoteRepository processedRemoteRepository;
    private final SftpProfileRepository sftpProfileRepository;
    private final OracleProfileRepository oracleProfileRepository;
    private final DocTypeMappingRepository docTypeMappingRepository;
    private final NamingService namingService;
    private final RunLogger runLogger;

    private final ObjectMapper objectMapper = new ObjectMapper();

    public ProcedureExecutionService(
            AppHome appHome,
            ProcedureRepository procedureRepository,
            PipelineStepRepository pipelineStepRepository,
            RunRepository runRepository,
            ArtifactRepository artifactRepository,
            ProcessedRemoteRepository processedRemoteRepository,
            SftpProfileRepository sftpProfileRepository,
            OracleProfileRepository oracleProfileRepository,
            DocTypeMappingRepository docTypeMappingRepository,
            NamingService namingService,
            RunLogger runLogger
    ) {
        this.appHome = appHome;
        this.procedureRepository = procedureRepository;
        this.pipelineStepRepository = pipelineStepRepository;
        this.runRepository = runRepository;
        this.artifactRepository = artifactRepository;
        this.processedRemoteRepository = processedRemoteRepository;
        this.sftpProfileRepository = sftpProfileRepository;
        this.oracleProfileRepository = oracleProfileRepository;
        this.docTypeMappingRepository = docTypeMappingRepository;
        this.namingService = namingService;
        this.runLogger = runLogger;
    }

    public RunEntity runNow(long procedureId, RunTrigger trigger) {
        ProcedureEntity procedure = procedureRepository.findById(procedureId)
                .orElseThrow(() -> new IllegalArgumentException("Procedure not found: " + procedureId));

        RunEntity run = new RunEntity();
        run.setProcedure(procedure);
        run.setTriggerType(trigger);
        run.setStatus(RunStatus.RUNNING);
        run.setStartedAt(Instant.now());
        run.setCorrelationId(MDC.get("corrId"));
        run = runRepository.save(run);

        ZoneId zoneId = ZoneId.of(Optional.ofNullable(procedure.getTimeZone()).orElse("Europe/Sofia"));
        Path workDir = appHome.resolve("work").resolve("run-" + run.getId());
        try {
            Files.createDirectories(workDir);
        } catch (IOException e) {
            // continue; some steps may not need it
        }
        ExecutionContext ctx = new ExecutionContext(procedure, run, appHome.getPath(), workDir, zoneId);

        runLogger.info(run, null, null, "Run started (trigger=" + trigger + ") for procedure '" + procedure.getName() + "'");

        List<PipelineStepEntity> steps = pipelineStepRepository.findByProcedureOrderByOrdAsc(procedure);

        try {
            for (PipelineStepEntity step : steps) {
                StepType type = step.getStepType();
                int ord = step.getOrd();
                Map<String, Object> params = parseParams(step.getParamsJson());
                runLogger.info(run, type, ord, "Step start");
                switch (type) {
                    case ARCHIVE -> executeArchive(step, params, ctx);
                    case SFTP_UPLOAD -> executeSftpUpload(step, params, ctx);
                    case SFTP_DOWNLOAD -> executeSftpDownload(step, params, ctx);
                    case SFTP_MOVE -> executeSftpMove(step, params, ctx);
                    case ORACLE_STORE -> executeOracleStore(step, params, ctx);
                    case LOCAL_CLEANUP -> executeLocalCleanup(step, params, ctx);
                    default -> throw new IllegalStateException("Unsupported step: " + type);
                }
                runLogger.info(run, type, ord, "Step OK");
            }
            run.setStatus(RunStatus.SUCCESS);
            run.setEndedAt(Instant.now());
            runRepository.save(run);
            runLogger.info(run, null, null, "Run finished SUCCESS");
            return run;
        } catch (Exception e) {
            run.setStatus(RunStatus.FAILED);
            run.setEndedAt(Instant.now());
            run.setErrorSummary(e.getMessage());
            runRepository.save(run);
            runLogger.error(run, null, null, "Run finished FAILED: " + e.getMessage(), e);
            return run;
        }
    }

    private Map<String, Object> parseParams(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }

    // -----------------
    // Step: ARCHIVE
    // -----------------
    private void executeArchive(PipelineStepEntity step, Map<String, Object> params, ExecutionContext ctx) throws Exception {
        String sourceDirStr = asString(params.get("sourceDir"));
        String outputDirStr = asString(params.get("outputDir"));
        String strategy = Optional.ofNullable(asString(params.get("strategy"))).orElse("TAR_GZ");

        if (sourceDirStr == null || sourceDirStr.isBlank()) {
            throw new IllegalArgumentException("ARCHIVE.sourceDir is required");
        }
        Path sourceDir = Path.of(sourceDirStr).toAbsolutePath().normalize();
        if (!Files.isDirectory(sourceDir)) {
            throw new IllegalArgumentException("ARCHIVE.sourceDir is not a directory: " + sourceDir);
        }

        Path outputDir = (outputDirStr == null || outputDirStr.isBlank())
                ? ctx.getAppHome().resolve("out")
                : Path.of(outputDirStr).toAbsolutePath().normalize();
        Files.createDirectories(outputDir);

        String artifactName = namingService.nextName(ctx.getProcedure(), LocalDate.now(ctx.getZoneId()));
        ctx.setArtifactName(artifactName);
        ctx.getRun().setArtifactName(artifactName);
        runRepository.save(ctx.getRun());

        Path outFile = outputDir.resolve(artifactName);
        runLogger.info(ctx.getRun(), StepType.ARCHIVE, step.getOrd(), "Archive strategy=" + strategy + ", source=" + sourceDir + ", out=" + outFile);

        switch (strategy) {
            case "TAR_GZ" -> createTar(sourceDir, outFile, true);
            case "TAR_ONLY" -> createTar(sourceDir, outFile, false);
            case "GZIP_EACH_FILE" -> createTarOfGzFiles(sourceDir, outFile, false, ctx.getWorkDir());
            case "GZIP_EACH_FILE_THEN_TAR" -> createTarOfGzFiles(sourceDir, outFile, true, ctx.getWorkDir());
            default -> throw new IllegalArgumentException("Unknown ARCHIVE.strategy: " + strategy);
        }

        ArtifactEntity artifact = new ArtifactEntity();
        artifact.setRun(ctx.getRun());
        artifact.setProcedure(ctx.getProcedure());
        artifact.setKind(ArtifactKind.ARCHIVE);
        artifact.setName(artifactName);
        artifact.setLocalPath(outFile.toString());
        artifact.setSizeBytes(Files.size(outFile));
        artifact.setSha256(sha256Hex(outFile));
        artifactRepository.save(artifact);
        ctx.setPrimaryArtifact(artifact);

        runLogger.info(ctx.getRun(), StepType.ARCHIVE, step.getOrd(), "Archive created size=" + artifact.getSizeBytes() + " sha256=" + artifact.getSha256());
    }

    private void createTar(Path sourceDir, Path outFile, boolean gzip) throws Exception {
        OutputStream fos = Files.newOutputStream(outFile, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        if (gzip) {
            fos = new GZIPOutputStream(fos);
        }
        try (TarArchiveOutputStream tarOut = new TarArchiveOutputStream(fos)) {
            tarOut.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
            List<Path> files = Files.walk(sourceDir)
                    .filter(p -> Files.isRegularFile(p))
                    .collect(Collectors.toList());
            for (Path file : files) {
                String entryName = sourceDir.relativize(file).toString().replace('\\', '/');
                TarArchiveEntry entry = new TarArchiveEntry(file.toFile(), entryName);
                tarOut.putArchiveEntry(entry);
                try (InputStream in = Files.newInputStream(file)) {
                    in.transferTo(tarOut);
                }
                tarOut.closeArchiveEntry();
            }
            tarOut.finish();
        }
    }

    private void createTarOfGzFiles(Path sourceDir, Path outFile, boolean gzipOuter, Path workDir) throws Exception {
        Path tmp = workDir.resolve("gz-files");
        if (Files.exists(tmp)) {
            FileUtils.deleteDirectory(tmp.toFile());
        }
        Files.createDirectories(tmp);

        // Create gz for each file under temp
        List<Path> files = Files.walk(sourceDir)
                .filter(p -> Files.isRegularFile(p))
                .collect(Collectors.toList());
        for (Path file : files) {
            Path rel = sourceDir.relativize(file);
            Path gzPath = tmp.resolve(rel.toString() + ".gz");
            Files.createDirectories(gzPath.getParent());
            try (InputStream in = Files.newInputStream(file);
                 OutputStream out = new GZIPOutputStream(Files.newOutputStream(gzPath, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING))) {
                in.transferTo(out);
            }
        }

        // Tar temp gz folder
        OutputStream fos = Files.newOutputStream(outFile, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        if (gzipOuter) {
            fos = new GZIPOutputStream(fos);
        }
        try (TarArchiveOutputStream tarOut = new TarArchiveOutputStream(fos)) {
            tarOut.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
            List<Path> gzFiles = Files.walk(tmp)
                    .filter(p -> Files.isRegularFile(p))
                    .collect(Collectors.toList());
            for (Path file : gzFiles) {
                String entryName = tmp.relativize(file).toString().replace('\\', '/');
                TarArchiveEntry entry = new TarArchiveEntry(file.toFile(), entryName);
                tarOut.putArchiveEntry(entry);
                try (InputStream in = Files.newInputStream(file)) {
                    in.transferTo(tarOut);
                }
                tarOut.closeArchiveEntry();
            }
            tarOut.finish();
        }
        FileUtils.deleteDirectory(tmp.toFile());
    }

    // -----------------
    // Step: SFTP_UPLOAD
    // -----------------
    private void executeSftpUpload(PipelineStepEntity step, Map<String, Object> params, ExecutionContext ctx) throws Exception {
        ArtifactEntity artifact = requirePrimaryArtifact(ctx);
        String profileName = asString(params.get("profile"));
        if (profileName == null || profileName.isBlank()) {
            throw new IllegalArgumentException("SFTP_UPLOAD.profile is required");
        }
        boolean overwrite = asBoolean(params.get("overwrite"), false);
        String remoteDirOverride = asString(params.get("remoteDir"));

        SftpProfileEntity profile = sftpProfileRepository.findByName(profileName)
                .orElseThrow(() -> new IllegalArgumentException("SFTP profile not found: " + profileName));

        String remoteDir = firstNonBlank(remoteDirOverride, profile.getRemoteDir(), ".");
        String fileName = Path.of(artifact.getLocalPath()).getFileName().toString();
        String remotePath = joinRemote(remoteDir, fileName);

        runLogger.info(ctx.getRun(), StepType.SFTP_UPLOAD, step.getOrd(), "Uploading to sftp://" + profile.getHost() + ":" + profile.getPort() + remotePath);

        try (SSHClient ssh = new SSHClient()) {
            ssh.addHostKeyVerifier(new PromiscuousVerifier());
            ssh.connect(profile.getHost(), profile.getPort());
            authenticate(ssh, profile);
            try (SFTPClient sftp = ssh.newSFTPClient()) {
                ensureRemoteDir(sftp, remoteDir);
                if (!overwrite && existsRemote(sftp, remotePath)) {
                    throw new IllegalStateException("Remote file exists and overwrite=false: " + remotePath);
                }
                sftp.put(artifact.getLocalPath(), remotePath);
            }
        }

        artifact.setRemotePath(remotePath);
        artifactRepository.save(artifact);
        runLogger.info(ctx.getRun(), StepType.SFTP_UPLOAD, step.getOrd(), "Upload OK -> " + remotePath);
    }

    // -----------------
    // Step: SFTP_DOWNLOAD
    // -----------------
    private void executeSftpDownload(PipelineStepEntity step, Map<String, Object> params, ExecutionContext ctx) throws Exception {
        String profileName = asString(params.get("profile"));
        if (profileName == null || profileName.isBlank()) {
            throw new IllegalArgumentException("SFTP_DOWNLOAD.profile is required");
        }
        SftpProfileEntity profile = sftpProfileRepository.findByName(profileName)
                .orElseThrow(() -> new IllegalArgumentException("SFTP profile not found: " + profileName));

        String selector = Optional.ofNullable(asString(params.get("selector"))).orElse("SAME_AS_UPLOADED");
        String pattern = asString(params.get("pattern"));
        String localDirStr = asString(params.get("localDir"));
        Path localDir = (localDirStr == null || localDirStr.isBlank()) ? ctx.getAppHome().resolve("in") : Path.of(localDirStr);
        Files.createDirectories(localDir);

        String remoteDir = firstNonBlank(profile.getRemoteDir(), ".");

        String remotePath;
        if ("SAME_AS_UPLOADED".equals(selector)) {
            ArtifactEntity primary = requirePrimaryArtifact(ctx);
            if (primary.getRemotePath() == null || primary.getRemotePath().isBlank()) {
                remotePath = joinRemote(remoteDir, primary.getName());
            } else {
                remotePath = primary.getRemotePath();
            }
        } else if ("EXACT_NAME".equals(selector)) {
            if (pattern == null || pattern.isBlank()) throw new IllegalArgumentException("SFTP_DOWNLOAD.pattern is required for EXACT_NAME");
            remotePath = joinRemote(remoteDir, pattern);
        } else if ("LATEST_MATCHING".equals(selector)) {
            if (pattern == null || pattern.isBlank()) throw new IllegalArgumentException("SFTP_DOWNLOAD.pattern is required for LATEST_MATCHING");
            remotePath = findLatestMatching(profile, remoteDir, pattern, ctx);
        } else if ("MANUAL_PICK".equals(selector)) {
            if (pattern == null || pattern.isBlank()) throw new IllegalArgumentException("SFTP_DOWNLOAD.pattern must contain remote path for MANUAL_PICK");
            remotePath = pattern;
        } else {
            throw new IllegalArgumentException("Unknown SFTP_DOWNLOAD.selector: " + selector);
        }

        // idempotency: skip if processed
        if (processedRemoteRepository.findByProcedureAndRemotePath(ctx.getProcedure(), remotePath).isPresent()) {
            runLogger.warn(ctx.getRun(), StepType.SFTP_DOWNLOAD, step.getOrd(), "Skip download; already processed: " + remotePath);
            return;
        }

        String fileName = Path.of(remotePath).getFileName().toString();
        Path localPath = localDir.resolve(fileName).toAbsolutePath().normalize();

        runLogger.info(ctx.getRun(), StepType.SFTP_DOWNLOAD, step.getOrd(), "Downloading " + remotePath + " -> " + localPath);

        try (SSHClient ssh = new SSHClient()) {
            ssh.addHostKeyVerifier(new PromiscuousVerifier());
            ssh.connect(profile.getHost(), profile.getPort());
            authenticate(ssh, profile);
            try (SFTPClient sftp = ssh.newSFTPClient()) {
                sftp.get(remotePath, localPath.toString());
            }
        }

        ArtifactEntity artifact = new ArtifactEntity();
        artifact.setRun(ctx.getRun());
        artifact.setProcedure(ctx.getProcedure());
        artifact.setKind(ArtifactKind.DOWNLOAD);
        artifact.setName(fileName);
        artifact.setLocalPath(localPath.toString());
        artifact.setRemotePath(remotePath);
        artifact.setSizeBytes(Files.size(localPath));
        artifact.setSha256(sha256Hex(localPath));
        artifactRepository.save(artifact);
        ctx.setPrimaryArtifact(artifact);

        ProcessedRemoteEntity pr = new ProcessedRemoteEntity();
        pr.setProcedure(ctx.getProcedure());
        pr.setRun(ctx.getRun());
        pr.setConnRef(profileName);
        pr.setRemotePath(remotePath);
        pr.setSha256(artifact.getSha256());
        pr.setProcessedAt(Instant.now());
        processedRemoteRepository.save(pr);

        runLogger.info(ctx.getRun(), StepType.SFTP_DOWNLOAD, step.getOrd(), "Download OK");
    }

    // -----------------
    // Step: SFTP_MOVE
    // -----------------
    private void executeSftpMove(PipelineStepEntity step, Map<String, Object> params, ExecutionContext ctx) throws Exception {
        String profileName = asString(params.get("profile"));
        if (profileName == null || profileName.isBlank()) {
            throw new IllegalArgumentException("SFTP_MOVE.profile is required");
        }
        SftpProfileEntity profile = sftpProfileRepository.findByName(profileName)
                .orElseThrow(() -> new IllegalArgumentException("SFTP profile not found: " + profileName));

        ArtifactEntity artifact = requirePrimaryArtifact(ctx);
        String targetDir = asString(params.get("targetDir"));
        if (targetDir == null || targetDir.isBlank()) {
            throw new IllegalArgumentException("SFTP_MOVE.targetDir is required");
        }
        String suffix = Optional.ofNullable(asString(params.get("suffix"))).orElse("");

        String remotePath = firstNonBlank(artifact.getRemotePath(), joinRemote(profile.getRemoteDir(), artifact.getName()));
        String fileName = Path.of(remotePath).getFileName().toString();
        String targetPath = joinRemote(targetDir, fileName + suffix);

        runLogger.info(ctx.getRun(), StepType.SFTP_MOVE, step.getOrd(), "Remote rename " + remotePath + " -> " + targetPath);
        try (SSHClient ssh = new SSHClient()) {
            ssh.addHostKeyVerifier(new PromiscuousVerifier());
            ssh.connect(profile.getHost(), profile.getPort());
            authenticate(ssh, profile);
            try (SFTPClient sftp = ssh.newSFTPClient()) {
                ensureRemoteDir(sftp, targetDir);
                sftp.rename(remotePath, targetPath);
            }
        }

        artifact.setRemotePath(targetPath);
        artifactRepository.save(artifact);
    }

    // -----------------
    // Step: ORACLE_STORE
    // -----------------
    private void executeOracleStore(PipelineStepEntity step, Map<String, Object> params, ExecutionContext ctx) throws Exception {
        ArtifactEntity artifact = requirePrimaryArtifact(ctx);
        String profileName = asString(params.get("profile"));
        if (profileName == null || profileName.isBlank()) {
            throw new IllegalArgumentException("ORACLE_STORE.profile is required");
        }
        OracleProfileEntity profile = oracleProfileRepository.findByName(profileName)
                .orElseThrow(() -> new IllegalArgumentException("Oracle profile not found: " + profileName));

        String table = asString(params.get("table"));
        String schema = asString(params.get("schema"));
        if (table == null || table.isBlank()) {
            throw new IllegalArgumentException("ORACLE_STORE.table is required");
        }
        String storage = Optional.ofNullable(asString(params.get("storage"))).orElse("AUTO");

        // Optional UI mapping json (built by wizard).
        Map<String, Object> mappingSpec = null;
        String mappingJson = asString(params.get("mappingJson"));
        if (mappingJson != null && !mappingJson.isBlank()) {
            try {
                mappingSpec = objectMapper.readValue(mappingJson, new com.fasterxml.jackson.core.type.TypeReference<>() {});
                if ((schema == null || schema.isBlank()) && mappingSpec.get("schema") != null) {
                    schema = String.valueOf(mappingSpec.get("schema"));
                }
                if ((table == null || table.isBlank()) && mappingSpec.get("table") != null) {
                    table = String.valueOf(mappingSpec.get("table"));
                }
            } catch (Exception ignored) {
                // keep heuristics mode
            }
        }

        // resolve docTypeId from extension mapping (e.g. BAC -> 59160)
        long docTypeId = docTypeMappingRepository.findByExtension(ctx.getProcedure().getExt())
                .map(DocTypeMappingEntity::getDocTypeId)
                .orElseThrow(() -> new IllegalStateException("No doc_type_mapping for extension: " + ctx.getProcedure().getExt()));

        String qualifiedTable = (schema != null && !schema.isBlank()) ? (schema + "." + table) : table;
        runLogger.info(ctx.getRun(), StepType.ORACLE_STORE, step.getOrd(), "Oracle insert into " + qualifiedTable + " (storage=" + storage + ")");

        try (Connection conn = DriverManager.getConnection(profile.getJdbcUrl(), profile.getUsername(), profile.getPassword())) {
            conn.setAutoCommit(false);

            // Discover columns
            Set<String> cols = new HashSet<>();
            try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM " + qualifiedTable + " WHERE 1=0")) {
                ResultSetMetaData md = rs.getMetaData();
                for (int i = 1; i <= md.getColumnCount(); i++) {
                    cols.add(md.getColumnName(i).toUpperCase(Locale.ROOT));
                }
            }

            // If UI mapping is present, it overrides the heuristic mapping.
            Map<String, Object> values = new LinkedHashMap<>();
            Map<String, Object> mappingCols = null;
            if (mappingSpec != null && mappingSpec.get("columns") instanceof Map<?, ?> m) {
                mappingCols = (Map<String, Object>) m;
            }

            if (mappingCols != null && !mappingCols.isEmpty()) {
                for (Map.Entry<String, Object> e : mappingCols.entrySet()) {
                    String colName = e.getKey();
                    if (colName == null) continue;
                    String colU = colName.toUpperCase(Locale.ROOT);
                    if (!cols.contains(colU)) continue;
                    if (!(e.getValue() instanceof Map<?, ?> entry)) continue;
                    String source = String.valueOf(entry.get("source"));
                    if (source == null || source.isBlank() || "null".equalsIgnoreCase(source)) continue;
                    Object v;
                    switch (source) {
                        case "DOC_TYPE_ID" -> v = docTypeId;
                        case "EXT" -> v = ctx.getProcedure().getExt();
                        case "ARTIFACT_NAME" -> v = artifact.getName();
                        case "FILESYS_PATH" -> v = firstNonBlank(artifact.getRemotePath(), artifact.getLocalPath());
                        case "FILESIZE" -> v = artifact.getSizeBytes();
                        case "NOW" -> v = Timestamp.from(Instant.now());
                        case "SHA256" -> v = artifact.getSha256();
                        case "FILECONTENT_BLOB" -> v = "__BLOB__";
                        case "FILECONTENT_CLOB" -> v = "__CLOB__";
                        case "CONST" -> {
                            String vv = entry.get("value") != null ? String.valueOf(entry.get("value")) : "";
                            if (vv.matches("^-?\\d+$")) v = Long.parseLong(vv);
                            else v = vv;
                        }
                        default -> v = null;
                    }
                    if (v != null) values.put(colU, v);
                }
            } else {
                // Heuristic mapping (works for typical ISS log tables)
                putIfPresent(cols, values, "ISS_ID", docTypeId);
                putIfPresent(cols, values, "LOGTYPE", ctx.getProcedure().getExt());
                putIfPresent(cols, values, "FILENAME", artifact.getName());
                putIfPresent(cols, values, "FILENAME_IN_FILESYS", firstNonBlank(artifact.getRemotePath(), artifact.getLocalPath()));
                putIfPresent(cols, values, "FILESIZE", artifact.getSizeBytes());
                // FILEDATE: let DB default if present, otherwise set
                if (cols.contains("FILEDATE")) {
                    values.put("FILEDATE", Timestamp.from(Instant.now()));
                }
                // Flags
                putIfPresent(cols, values, "DOWNLOADED", 0);
                putIfPresent(cols, values, "ISACTIVE", 0);
                putIfPresent(cols, values, "NOT_IN_DB", 1);
                putIfPresent(cols, values, "LOG_REGISTRATION", "backup-agent");
                putIfPresent(cols, values, "SIGNATURE", artifact.getSha256());
                putIfPresent(cols, values, "UNENCRYPTED_FILESIZE", artifact.getSizeBytes() != null ? artifact.getSizeBytes() : 0);
                putIfPresent(cols, values, "IS_ENCRYPTED", "0");
                putIfPresent(cols, values, "IS_DOWNLOADABLE", "0");
                putIfPresent(cols, values, "PROCESSING_STATUS", 0);
                putIfPresent(cols, values, "ARCHIVED", 0);

                boolean useClob = "CLOB".equalsIgnoreCase(storage);
                boolean useBlob = !useClob; // AUTO defaults to BLOB
                if ("AUTO".equalsIgnoreCase(storage)) {
                    // prefer BLOB if present, else CLOB
                    useBlob = cols.contains("FILECONTENT") || cols.contains("CONTENT") || cols.contains("BLOB_CONTENT");
                    useClob = !useBlob;
                }
                String contentCol = cols.contains("FILECONTENT") ? "FILECONTENT" : (cols.contains("CONTENT") ? "CONTENT" : null);
                if (contentCol == null) {
                    throw new IllegalStateException("Oracle table has no FILECONTENT/CONTENT column; configure table or mapping.");
                }
                values.put(contentCol, useClob ? "__CLOB__" : "__BLOB__");
            }

            if (values.values().stream().noneMatch(v -> "__BLOB__".equals(v) || "__CLOB__".equals(v))) {
                // If mapping is present but content is not mapped, try to fall back.
                String contentCol = cols.contains("FILECONTENT") ? "FILECONTENT" : (cols.contains("CONTENT") ? "CONTENT" : null);
                if (contentCol != null && !values.containsKey(contentCol)) {
                    values.put(contentCol, "__BLOB__");
                }
            }

            String sql = "INSERT INTO " + qualifiedTable + " (" + String.join(",", values.keySet()) + ") VALUES (" + values.keySet().stream().map(k -> "?").collect(Collectors.joining(",")) + ")";

            List<java.io.Closeable> closers = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                int idx = 1;
                for (Map.Entry<String, Object> en : values.entrySet()) {
                    if ("__CLOB__".equals(en.getValue())) {
                        Path file = Path.of(artifact.getLocalPath());
                        Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8);
                        closers.add(r);
                        ps.setCharacterStream(idx++, r);
                    } else if ("__BLOB__".equals(en.getValue())) {
                        Path file = Path.of(artifact.getLocalPath());
                        InputStream in = Files.newInputStream(file);
                        closers.add(in);
                        long len = Files.size(file);
                        ps.setBinaryStream(idx++, in, len);
                    } else {
                        ps.setObject(idx++, en.getValue());
                    }
                }
                ps.executeUpdate();
            } finally {
                for (java.io.Closeable c : closers) {
                    try { c.close(); } catch (Exception ignored) {}
                }
            }

            conn.commit();
        }

        runLogger.info(ctx.getRun(), StepType.ORACLE_STORE, step.getOrd(), "Oracle insert OK");
    }

    private void putIfPresent(Set<String> cols, Map<String, Object> values, String col, Object value) {
        if (cols.contains(col)) {
            values.put(col, value);
        }
    }

    // -----------------
    // Step: LOCAL_CLEANUP
    // -----------------
    private void executeLocalCleanup(PipelineStepEntity step, Map<String, Object> params, ExecutionContext ctx) throws Exception {
        String pathStr = asString(params.get("path"));
        if (pathStr == null || pathStr.isBlank()) {
            // default: cleanup work dir
            pathStr = ctx.getWorkDir().toString();
        }
        Path target = Path.of(pathStr).toAbsolutePath().normalize();

        Integer retainDays = asInt(params.get("retainDays"));
        Integer retainCount = asInt(params.get("retainCount"));

        // Safety: only delete inside app home or inside /tmp
        if (!target.startsWith(ctx.getAppHome()) && !target.startsWith(Path.of("/tmp"))) {
            throw new IllegalArgumentException("LOCAL_CLEANUP refuses to delete outside appHome or /tmp: " + target);
        }

        if (!Files.exists(target)) {
            runLogger.warn(ctx.getRun(), StepType.LOCAL_CLEANUP, step.getOrd(), "Path does not exist: " + target);
            return;
        }

        if (Files.isRegularFile(target)) {
            Files.deleteIfExists(target);
            runLogger.info(ctx.getRun(), StepType.LOCAL_CLEANUP, step.getOrd(), "Deleted file: " + target);
            return;
        }

        if (retainDays != null && retainDays > 0) {
            Instant cutoff = Instant.now().minus(Duration.ofDays(retainDays));
            try (var stream = Files.list(target)) {
                for (Path p : stream.collect(Collectors.toList())) {
                    try {
                        if (Files.isRegularFile(p) && Files.getLastModifiedTime(p).toInstant().isBefore(cutoff)) {
                            Files.deleteIfExists(p);
                        }
                    } catch (Exception ignored) {
                    }
                }
            }
            runLogger.info(ctx.getRun(), StepType.LOCAL_CLEANUP, step.getOrd(), "Cleanup by retainDays=" + retainDays + " done");
        }

        if (retainCount != null && retainCount > 0) {
            List<Path> files = Files.list(target)
                    .filter(Files::isRegularFile)
                    .sorted((a, b) -> {
                        try {
                            return Files.getLastModifiedTime(b).compareTo(Files.getLastModifiedTime(a));
                        } catch (IOException e) {
                            return 0;
                        }
                    })
                    .collect(Collectors.toList());
            for (int i = retainCount; i < files.size(); i++) {
                try { Files.deleteIfExists(files.get(i)); } catch (Exception ignored) {}
            }
            runLogger.info(ctx.getRun(), StepType.LOCAL_CLEANUP, step.getOrd(), "Cleanup by retainCount=" + retainCount + " done");
        }
    }

    // -----------------
    // Helpers
    // -----------------
    private ArtifactEntity requirePrimaryArtifact(ExecutionContext ctx) {
        ArtifactEntity a = ctx.getPrimaryArtifact();
        if (a == null) throw new IllegalStateException("No primary artifact yet. Did you forget ARCHIVE or DOWNLOAD step?");
        if (a.getLocalPath() == null || a.getLocalPath().isBlank()) throw new IllegalStateException("Primary artifact has no local_path");
        return a;
    }

    private String sha256Hex(Path file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file); DigestInputStream dis = new DigestInputStream(in, md)) {
            byte[] buf = new byte[8192];
            while (dis.read(buf) != -1) {
                // reading
            }
        }
        return Hex.encodeHexString(md.digest());
    }

    private String asString(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private boolean asBoolean(Object o, boolean def) {
        if (o == null) return def;
        if (o instanceof Boolean b) return b;
        return Boolean.parseBoolean(String.valueOf(o));
    }

    private Integer asInt(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(String.valueOf(o));
        } catch (Exception e) {
            return null;
        }
    }

    private String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v;
        }
        return null;
    }

    private String joinRemote(String dir, String file) {
        if (dir == null || dir.isBlank() || ".".equals(dir)) {
            return "/" + file;
        }
        String d = dir.replaceAll("/+$", "");
        if (!d.startsWith("/")) d = "/" + d;
        return d + "/" + file;
    }

    private void authenticate(SSHClient ssh, SftpProfileEntity profile) throws IOException {
        String auth = Optional.ofNullable(profile.getAuthType()).orElse("PASSWORD").toUpperCase(Locale.ROOT);
        if (auth.contains("KEY")) {
            if (profile.getPrivateKeyPath() == null || profile.getPrivateKeyPath().isBlank()) {
                throw new IllegalArgumentException("SFTP profile authType=KEY requires privateKeyPath");
            }
            if (profile.getPassphrase() != null && !profile.getPassphrase().isBlank()) {
                ssh.authPublickey(profile.getUsername(), ssh.loadKeys(profile.getPrivateKeyPath(), profile.getPassphrase()));
            } else {
                ssh.authPublickey(profile.getUsername(), ssh.loadKeys(profile.getPrivateKeyPath()));
            }
        } else {
            if (profile.getPassword() == null) {
                throw new IllegalArgumentException("SFTP profile authType=PASSWORD requires password");
            }
            ssh.authPassword(profile.getUsername(), profile.getPassword());
        }
    }

    private boolean existsRemote(SFTPClient sftp, String remotePath) {
        try {
            sftp.stat(remotePath);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void ensureRemoteDir(SFTPClient sftp, String remoteDir) {
        if (remoteDir == null || remoteDir.isBlank() || ".".equals(remoteDir) || "/".equals(remoteDir)) return;
        String dir = remoteDir;
        if (!dir.startsWith("/")) dir = "/" + dir;
        String[] parts = dir.split("/");
        StringBuilder current = new StringBuilder();
        for (String p : parts) {
            if (p.isBlank()) continue;
            current.append('/').append(p);
            String path = current.toString();
            try {
                sftp.stat(path);
            } catch (Exception e) {
                try {
                    sftp.mkdirs(path);
                } catch (Exception ignored) {
                }
            }
        }
    }

    private String findLatestMatching(SftpProfileEntity profile, String remoteDir, String pattern, ExecutionContext ctx) throws Exception {
        String regex = globToRegex(pattern);
        try (SSHClient ssh = new SSHClient()) {
            ssh.addHostKeyVerifier(new PromiscuousVerifier());
            ssh.connect(profile.getHost(), profile.getPort());
            authenticate(ssh, profile);
            try (SFTPClient sftp = ssh.newSFTPClient()) {
                List<RemoteResourceInfo> list = sftp.ls(remoteDir);
                return list.stream()
                        .filter(i -> i.isRegularFile())
                        .filter(i -> i.getName().matches(regex))
                        .sorted((a, b) -> Long.compare(b.getAttributes().getMtime(), a.getAttributes().getMtime()))
                        .map(i -> joinRemote(remoteDir, i.getName()))
                        .findFirst()
                        .orElseThrow(() -> new IllegalStateException("No matching remote files in " + remoteDir + " for pattern " + pattern));
            }
        }
    }

    private String globToRegex(String glob) {
        StringBuilder sb = new StringBuilder();
        for (char c : glob.toCharArray()) {
            switch (c) {
                case '*' -> sb.append(".*");
                case '?' -> sb.append('.');
                case '.' -> sb.append("\\.");
                default -> {
                    if ("+()^$|{}[]\\".indexOf(c) >= 0) sb.append('\\');
                    sb.append(c);
                }
            }
        }
        return sb.toString();
    }
}
