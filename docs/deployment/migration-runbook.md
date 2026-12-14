# First deployment / migration runbook

The release-management-service gains a database for the first time with this change. There is no
cutover, no dual-read and no migration flag: the database is created empty and Flyway applies the
initial schema on the first deploy.

## What runs where

- **`release-management.db.enabled`** gates the whole persistence layer (`DatabaseConfig`, the JPA
  repositories, `E2eStatusService`/`E2eStatusController`). It is `false` by default
  (`server/src/main/resources/application.yml`) and is turned on per environment by the external
  `service-config` (`release-management-service-cloud-qa.yaml` / `-cloud-prod.yaml`) and by the
  `dev-db` / `ft-db` profiles. When it is `false` the service is exactly as stateless as before —
  the e2e endpoints are not registered and return 404.
- **Flyway** applies `db/migration/V1__release_management_service.sql` (`COMPONENT`, `BUILD`,
  `E2E_STATUS`) when `spring.flyway.enabled` is true (it follows `release-management.db.enabled`).
  `hibernate.ddl-auto=validate` then fails fast if the entities ever drift from the schema.
- `baseline-on-migrate` is **enabled only in `dev-db`/`ft-db`** (convenience against existing
  non-empty dev databases). It is **off in qa/prod**: the qa/prod database must be empty before
  the first deploy so Flyway runs `V1` rather than baselining past it.

## Behaviour notes

- `GET rest/api/1/e2e/component/{component}/version/{version}/status` is a pure database read. An
  **unknown** component or build returns `{"component":"…","version":"…","status":false}` — it does
  **not** return 404 and does not check the upstream release management system.
- `POST rest/api/1/e2e/component/{component}/version/{version}/status/{status}` validates the
  build upstream (`BuildService.getBuild`); an absent build returns 404 through the existing
  `ExceptionInfoHandler`. A present build is find-or-created locally and the `E2E_STATUS` row is
  upserted (one row per build, enforced by `UQ_E2E_STATUS` on `BUILD_ID`).
- The trailing slash is not matched (`.../status`); `.../status/` returns 404.

## Deploy to QA

1. Confirm the `[1.3] Integration & DB Tests` job is green (it runs `dbTest` with Testcontainers).
2. DBA provides an **empty** `release_management_service` database on the qa PostgreSQL 16+.
3. `helm upgrade --atomic --install` (the `[2.0] Deploy to OKD QA` job). The pod starts, Flyway
   applies `V1`, Hibernate `validate` passes, the readiness probe turns green.
4. Smoke check the new endpoints, e.g.:
   `GET /rest/api/1/e2e/component/ReleaseManagementService/version/2.0.1/status` → `…:"status":false`.

## Deploy to PROD

Same flow, after an explicit go. The prod database must also be empty before the first deploy.

## Rollback

Redeploy the previous image. Flyway is forward-only; if a data floor is needed, restore the
pre-deploy `pg_dump`.
