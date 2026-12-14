# octopus-release-management-service

- Quality gates guide: `docs/QUALITY_GATES.md`
- Database: `docs/DATA_MODEL.md`, local setup `docs/deployment/local-postgres.md`, first deploy `docs/deployment/migration-runbook.md`. Run DB integration tests with `./gradlew :release-management-service:dbTest` (Testcontainers, not part of `build`).
