# Local PostgreSQL for development

The service keeps a database only when a profile enables it (`release-management.db.enabled=true`).
For local development use the `dev-db` profile on top of `dev`.

## First-time setup

1. Start a dedicated PostgreSQL 16 container (separate from the mockserver stack used by the
   `test` task):

   ```bash
   cd server/docker
   docker-compose -f docker-compose.local-postgres.yml --env-file .env.local-postgres up -d
   ```

   Defaults (in `.env.local-postgres.example`, copy to `.env.local-postgres` to override):
   database/user/password `release_management_service`, port `5432`, image `postgres:16`.

2. Run the service with both profiles:

   ```bash
   SPRING_PROFILES_ACTIVE=dev,dev-db ./gradlew :release-management-service:bootRun
   ```

   `dev-db` (`server/dev/application-dev-db.yml`) points at `localhost:5432`, enables Flyway
   (`baseline-on-migrate=true` for dev convenience) and sets `hibernate.ddl-auto=validate`, so
   Flyway applies `V1__release_management_service.sql` and Hibernate validates the entities
   against it on every startup.

## Daily workflow

- `docker-compose -f docker-compose.local-postgres.yml --env-file .env.local-postgres start` /
  `stop` to pause/resume.
- The data lives in the `release_management_service_postgres_data` named volume and survives
  restarts.

## Reset

```bash
docker-compose -f docker-compose.local-postgres.yml --env-file .env.local-postgres down -v
```

`down -v` removes the volume; the next `up` starts with an empty database that Flyway re-creates.

## Running the DB integration tests locally

```bash
./gradlew :release-management-service:dbTest
```

`dbTest` spins up its own throwaway PostgreSQL via Testcontainers (it does not use this compose
file) and is not part of `build`/`check`. On CI the `[1.3] Integration & DB Tests` job runs it.
