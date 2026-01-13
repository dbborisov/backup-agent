# Backup Agent (Java, Spring Boot)

Standalone fat JAR that archives local folders, moves artifacts through SFTP and Oracle, and tracks everything in a co-located H2 database.

## Build

```
mvn -DskipTests package
```

- Output jar: `target/backup-agent.jar`
- H2 database files: next to the jar (`appdb.mv.db` etc.). Jar location determines DB path.

## Run

```
java -jar target/backup-agent.jar
```

- Web UI: http://localhost:8080
- Default admin (after first start/setup): `admin` / `admin`

## Features (planned v1)
- Procedure builder: pipeline of steps (Archive → SFTP Upload/Download → Oracle Store → SFTP Move → Cleanup)
- Strict artifact naming: `<PREFIX><Y><MM><DD><SEQ>.<EXT>` with daily sequence in H2 (`daily_seq`).
- SFTP via SSHJ; archive via Apache Commons Compress; Oracle via JDBC streaming; scheduling via Quartz; DB migrations via Flyway.
- Web UI: Thymeleaf (setup wizard, dashboard, procedure builder placeholder).

## Dev Notes
- Java 21, Maven, Spring Boot.
- DataSource + Flyway URLs are computed at runtime from the jar directory.
- H2 runs in file mode with `AUTO_SERVER=TRUE` for external tools; `MODE=Oracle` for SQL compatibility.
- UI uses Thymeleaf templates; initial screen is a setup wizard when the DB is empty.
- Default security: in-memory admin from `app.security.*` properties (defaults to `admin/admin`). Replace with persistent accounts in a later iteration.
- Database schema is managed by Flyway migrations in `src/main/resources/db/migration`.
