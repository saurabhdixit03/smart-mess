# Flyway Implementation Plan

## Purpose

Introduce [Flyway](https://flywaydb.org/) as the schema owner for the Smart Mess backend so that database
changes become versioned, reviewable, and repeatable instead of being applied implicitly by Hibernate at
application startup.

This document is the implementation roadmap. Work through it one stage at a time, using a separate prompt
per stage. Each stage ends with a verification step and a report of completed work.

### Scope of this phase

This phase introduces the Flyway tooling and configuration only. It deliberately ships **no SQL migration
files**. The first migration is reserved for the upcoming AppSumo licensing work and will be introduced
separately (see [Future Migrations](#future-migrations)).

### Technical decisions

| Decision | Value | Rationale |
| --- | --- | --- |
| Production Hibernate `ddl-auto` | `none` | Flyway becomes the sole schema owner. Hibernate must never emit DDL in production. |
| Production Flyway | enabled | Production schema changes become versioned and auditable. |
| Local Hibernate `ddl-auto` | `update` | Preserves the existing local developer workflow unchanged. |
| Local Flyway | disabled | Local schema management stays with Hibernate. No migration ever runs against a developer's working database. |
| Production baseline version | `0` | The pre-Flyway schema is version 0. See [Baseline version must be explicit](#baseline-version-must-be-explicit). |
| `baseline-on-migrate` | `true` | Allows Flyway to adopt the existing non-empty production schema if the history table is ever absent. On the confirmed production state — where the table and a successful baseline row already exist — this setting is **inert**: Flyway skips the baseline branch entirely and never consults it. |
| Pre-deploy remediation | **none required — the production baseline already exists** | Production already holds a valid, successful version-0 `BASELINE` row. There is nothing to remediate. The earlier drop-and-rebaseline design was built on the false premise that the history table was empty and is now obsolete. See [Production deployment runbook](#production-deployment-runbook) and [Obsolete procedure](#obsolete-procedure-drop-and-rebaseline-historical-do-not-execute). |
| Application tables in production | **kept unchanged** | The 22 application tables and their schema are preserved, and the existing `flyway_schema_history` table and its baseline row are preserved too. This deployment changes no schema. |
| Data-loss position | **data loss acceptable** | The owner has confirmed Smart Mess is not in production use, that existing application data may be lost, and that a fresh database is acceptable. A full schema-and-data backup with a restore test is therefore **not** a deployment blocker; a schema-only export and an Aiven snapshot are optional precautions. |
| `clean-disabled` | `true` | `flyway clean` must never be able to drop production tables. This is also the Spring Boot default. |
| `validate-on-migrate` | `true` | Detects changed checksums on already-applied migrations. Also the default. |
| `out-of-order` | `false` | Prevents a late-added low-numbered migration from silently applying after later versions. Also the default. |
| V1 SQL migration in this phase | **none** | Reserved for AppSumo licensing. |
| Existing test database configurations | preserved | No test changes its datasource or `ddl-auto` behaviour; only Flyway is switched off for them. |

### Non-goals

- No application source code changes.
- No entity changes.
- No frontend changes.
- No AppSumo licensing implementation.
- No production database access or modification from a development machine.
- No unrelated refactoring.

---

## Background and key findings

These findings were established by inspecting the Flyway 11.7.2, Spring Boot 3.5.16, Hibernate 6.6.53 and
MySQL Connector/J 9.7.0 sources directly. They constrain the plan and should not be re-derived from memory.

The versions above are the ones the project actually resolves. Spring Boot 3.5.16 manages them through its
dependency BOM: `flyway-core` and `flyway-mysql` at 11.7.2, and `mysql-connector-j` at 9.7.0. The project
declares all three without an explicit `<version>`, so it inherits the BOM's versions.

### Current state

- The backend has **no migration framework**. There is no `db/migration` directory and no `.sql` file in the
  repository.
- Both `application.properties` and `application-prod.properties` set `spring.jpa.hibernate.ddl-auto=update`,
  so Hibernate mutates the schema on every application start.
- Production is hosted on **Render** with **MySQL on Aiven**. The backend is built by
  `backend/dockerfile`, which runs Maven inside the container.
- `README.md` already instructs operators to back up the database before deploying a release that changes
  the schema.
- `BillingWorkerDatabaseIntegrationTest` already sets `spring.flyway.enabled=false`. That property is inert
  today because the Flyway dependency is absent, but it means the test suite was written with Flyway in mind.

### Baseline version must be explicit

Spring Boot 3.5.16's `FlywayProperties.baselineVersion` default is **`"1"`**, not `"0"`.

With a baseline at version `1`, a `V1__...` migration resolves to `MigrationState.BASELINE_IGNORED` and
**never executes**, while application startup reports success. The licensing table would silently never be
created.

With a baseline at version `0`, `V1__...` resolves to `PENDING` and executes normally.

`spring.flyway.baseline-version=0` must therefore always be set explicitly. Never rely on the default.

### Baseline mechanics

- `baseline-on-migrate` is only consulted when the schema history table **does not exist**, which makes the
  operation one-shot and naturally idempotent.
- It is only applied when the schema is **non-empty**. Against an empty schema the baseline is skipped and
  all migrations run from scratch, which is the correct local behaviour.
- Without it, Flyway fails startup with `Found non-empty schema(s) ... but no schema history table`. That
  loud failure is the safe default and keeps the plan reversible.
- On MySQL the history table and the baseline marker are created by a **single** `CREATE TABLE ... AS SELECT`
  statement, so the baseline is atomic with respect to the table creation.
- The baseline marker row has `type = BASELINE`, `version = 0`, `checksum = NULL`, `execution_time = 0`.

### Correction: an existing history table prevents automatic baselining

The original version of this plan assumed that `baseline-on-migrate=true` alone would baseline the production
schema. **That assumption is wrong**, and it was disproved against a real production schema export.

The production database **already contains** a `flyway_schema_history` table. When that table exists, Flyway
never enters the baseline branch at all. From the Flyway 11.7.2 source:

- `Flyway.java:214` — the entire baseline block is guarded by `if (!schemaHistory.exists())`. With the table
  present, the block is skipped and `baseline-on-migrate` is never consulted.
- Flyway then reads the applied migrations from that table and reports the current schema version.
- `DbBaseline.java:96-111` — even invoking `baseline()` manually compares the configured
  `(baselineVersion, baselineDescription)` against the stored baseline marker and throws *"Unable to baseline
  schema history table ... as it has already been baselined with (...)"* on a mismatch.
- `DbRepair` does **not** help. It only removes failed migrations, deletes missing ones and aligns checksums.
  It never creates a baseline marker.

**Confirmed production state.** When the production database was inspected for this rollout, the history table
already held **exactly one successful version-0 `BASELINE` row** (`description` and `script` both
`Existing production schema`, `installed_by` `avnadmin`, `success` 1), alongside the 22 intact application
tables and no applied SQL migrations. **The production baseline was already present before this project
inspected it — this project did not create it, and must not remove it.**

**Consequence for this rollout.** With a valid baseline in place, Flyway's startup path skips the baseline
branch entirely, validates the existing marker and reports that the schema is up to date. **No schema change
is required and none is performed.** The deployment procedure is therefore a verification-and-deploy
procedure, not a remediation — see [Production deployment runbook](#production-deployment-runbook).

**The earlier remediation is obsolete.** An earlier revision of this plan proposed dropping the history table
so that Flyway would recreate and baseline it. That remedy was designed for an *empty* history table; the
production table is not empty, so the remedy was unnecessary and would have been destructive. It is retained
only as a non-executable historical record — see
[Obsolete procedure](#obsolete-procedure-drop-and-rebaseline-historical-do-not-execute).

The existing table's *structure* is not a problem. A column-by-column comparison of the production
`flyway_schema_history` against the one Flyway 11.7.2 creates showed they are identical: the same ten
columns, the same `PRIMARY KEY (installed_rank)`, the same `flyway_schema_history_s_idx` key on `success`, and
the same engine and collation.

### The baseline row is the anchor, not a V1 file

A comment-only `V1__baseline_existing_schema.sql` is **not** used. Flyway records the baseline itself as a
synthetic `BASELINE`-type row; a separate empty `V1` file would add a second, misleading row implying the
schema was created by a migration that did nothing.

The human-readable explanation of the hand-off belongs in `spring.flyway.baseline-description`, which is
written into the `description` column of a **newly created** `BASELINE` row. It is **not** compared against an
existing baseline row on a normal migrate, so on the current production state it is inert — it only becomes
relevant if the history table is ever absent and a fresh baseline is created.

Flyway abbreviates that description to the column width (50 characters). Keep the description at or below
50 characters so it is not silently truncated. `Existing production schema` is 28 characters and matches the
value already stored in production.

### MySQL DDL is not transactional

Flyway's `MySQLDatabase.supportsDdlTransactions()` returns `false`. MySQL commits DDL statements
immediately, so a migration that fails part-way leaves earlier statements applied. Flyway records a failed
migration row and refuses to proceed on the next start until `flyway repair` is run.

**`flyway repair` only fixes Flyway's own metadata.** It removes failed entries, removes entries for
migrations that are no longer on the filesystem, and realigns checksums. It does **not** undo the DDL that
already ran — the partially applied schema changes are committed and must be corrected by hand or restored
from a backup. See [Partial DDL recovery procedure](#partial-ddl-recovery-procedure) in the production
deployment runbook.

Practical consequences:

- Keep each migration small and individually verifiable.
- Never bundle multiple risky DDL operations into one migration.
- Take a fresh schema export before applying any **real SQL migration** to production. This matters for
  future migrations that change application tables; it does not apply to this deployment, which applies no
  migration and changes no schema.
- Never use `flyway clean` as a recovery mechanism — it drops every object in the schema, including all
  application tables and their data.

### `flyway-mysql` is a separate artifact

`flyway-core` 11.7.2 contains no MySQL database classes. MySQL support lives entirely in the separate
`flyway-mysql` artifact. Without it, Flyway has no MySQL database plugin and startup fails with
`Unsupported Database`.

Spring Boot 3.5.16's dependency management provides both artifacts at version **11.7.2**, so no explicit
`<version>` element is required.

### Known limitation: `ddl-auto=validate` is not deployable yet

The production schema contains **native MySQL `ENUM`** columns on `menu_intelligence_analysis_runs`, while
the entity maps them with `@Enumerated(EnumType.STRING)` and `length = 20`, which Hibernate expects as
`varchar(20)`.

Tracing Hibernate 6.6.53's `AbstractSchemaValidator.validateColumnType` through
`ColumnDefinitions.hasMatchingType` and `Dialect.equivalentTypes` shows that this mismatch is reported as
a type error:

- The MySQL driver reports an `ENUM` column as JDBC type `CHAR` (27), not as an enum code.
- Hibernate's enum-to-varchar equivalence rule only applies when the *expected* type is an enum code
  (6000/6001), which it is not.
- The fallback comparison of type names, `varchar` against `enum`, also fails.

So `spring.jpa.hibernate.ddl-auto=validate` would fail application startup on the affected columns.

**This phase therefore uses `ddl-auto=none` in production.** Moving to `validate` is a separate follow-up
that first has to resolve the entity and `ENUM` divergence. This is tracked in
[Known follow-up work](#known-follow-up-work).

---

## Stage 1: Repository inspection and feature branch preparation

### Objective

Establish a clean, correct starting point on a dedicated branch before any code changes.

### Steps

1. Confirm the current branch and the relationship between local `main` and `origin/main`.
2. Fetch the remote so the local `origin/main` tracking ref is current.
3. Fast-forward local `main` to `origin/main` using `--ff-only`, which cannot create a merge commit and
   fails loudly if `main` has diverged.
4. Create the feature branch `feature/flyway-schema-migration` from the synchronized `main`.
5. Verify the branch tip, upstream tracking and the resulting commit.

### Commands

```bash
# 1. Current branch and relationship to origin/main
git branch --show-current
git branch -vv
git rev-list --left-right --count main...origin/main

# 2. Bring the remote tracking ref up to date
git fetch origin
git ls-remote origin refs/heads/main

# 3. Fast-forward local main. --ff-only fails rather than merging.
git checkout main
git merge --ff-only origin/main

# 4. Create the feature branch
git checkout -b feature/flyway-schema-migration main

# 5. Verify
git log --oneline -3
git branch -vv
git rev-parse HEAD
git rev-parse origin/main
```

### Acceptance criteria

- `git branch --show-current` prints `feature/flyway-schema-migration`.
- The branch tip equals `origin/main` at the time of creation, confirmed by comparing `git rev-parse HEAD`
  with `git rev-parse origin/main`.
- Local `main` is an ancestor of `origin/main`, with no divergence.

### Risks

- **`origin/main` can move between the fetch and the branch creation.** Re-run `git fetch origin` immediately
  before step 3 and re-check the SHA. The `--ff-only` merge and the step 5 verification both catch drift.
- **`--ff-only` fails if `main` has diverged from `origin/main`.** That failure is intentional and safe.
  Resolve the divergence explicitly rather than forcing the merge with `--force`.

---

## Stage 2: Add Flyway dependencies

### Objective

Add the Flyway artifacts required for MySQL support, using the versions managed by Spring Boot.

### File to modify

`backend/pom.xml`

### Change location

Inside the `<dependencies>` block, which spans lines 40 to 148. Insert immediately after the MySQL connector
block, which occupies lines 86 to 91, so that the database-related dependencies sit together.

### Exact change

```xml
        <!-- MySQL -->
        <dependency>
            <groupId>com.mysql</groupId>
            <artifactId>mysql-connector-j</artifactId>
            <scope>runtime</scope>
        </dependency>

        <!-- Flyway - schema migration. MySQL support requires flyway-mysql. -->
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-core</artifactId>
        </dependency>

        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-mysql</artifactId>
        </dependency>
```

### Notes

- **No `<version>` elements.** Spring Boot 3.5.16 manages both artifacts at `11.7.2`. Adding an explicit
  version would drift from the managed version and should be avoided.
- Both dependencies use the default compile scope.
- `flyway-mysql` already depends on `flyway-core` transitively, but declaring `flyway-core` explicitly is
  correct practice and makes the intent clear to a reviewer.

### Verification

```bash
cd backend

# Confirm both artifacts resolve and the managed version is applied
mvn --batch-mode dependency:tree -Dincludes=org.flywaydb

# Confirm the MySQL database plugin is present on the classpath
mvn --batch-mode dependency:build-classpath -Dmdep.outputFile=cp.txt
grep -o "flyway-mysql-[0-9.]*\.jar" cp.txt
grep -o "flyway-core-[0-9.]*\.jar" cp.txt

# Confirm the build still compiles
mvn --batch-mode clean package -DskipTests
```

Expected output includes `org.flywaydb:flyway-core:jar:11.7.2` and
`org.flywaydb:flyway-mysql:jar:11.7.2`.

### Acceptance criteria

- `mvn dependency:tree` shows both artifacts at version 11.7.2 with no version conflicts.
- `mvn clean package -DskipTests` succeeds.
- No other file in the repository is modified.

### Risks

- **The Render Docker build resolves dependencies from Maven Central, not from the local Maven cache.** The
  local `~/.m2` cache already contains Flyway 11.7.2, but the container build does not use it. If the build
  environment cannot reach Maven Central, the build fails on dependency resolution. This happens before any
  database is contacted, so it is a safe failure, but it will block the deploy.
- `flyway-mysql` is easy to forget. Without it the application fails at startup with `Unsupported Database`.

---

## Stage 3: Configure production and local environments

### Objective

Enable Flyway in production with an explicit baseline, disable it locally, and prevent Hibernate from
issuing DDL in production.

### File to modify: `backend/src/main/resources/application-prod.properties`

**Change at line 20.** Replace the Hibernate schema mode:

```properties
# Before
spring.jpa.hibernate.ddl-auto=update

# After
spring.jpa.hibernate.ddl-auto=none
```

**Insert a new block after line 23**, that is, after the `spring.jpa.database-platform` line and before the
Demo Data Seeder block:

```properties
# ==========================================
# Flyway - Schema Migration
# ==========================================
# Flyway owns the production schema. Hibernate performs no DDL.
spring.flyway.enabled=true
spring.flyway.locations=classpath:db/migration
spring.flyway.baseline-on-migrate=true
# Explicit: the pre-Flyway schema is version 0. The Spring Boot default is 1,
# which would mark a V1 migration as BASELINE_IGNORED and skip it.
spring.flyway.baseline-version=0
spring.flyway.baseline-description=Existing production schema
spring.flyway.clean-disabled=true
spring.flyway.validate-on-migrate=true
spring.flyway.out-of-order=false
```

### File to modify: `backend/src/main/resources/application.properties`

**Insert after line 16**, that is, after the existing `spring.jpa.hibernate.ddl-auto=update` line:

```properties
# ==========================================
# Flyway - Schema Migration
# ==========================================
# Local development keeps Hibernate as the schema owner.
# Flyway is disabled so no migration runs against a developer's database.
spring.flyway.enabled=false
```

The existing `spring.jpa.hibernate.ddl-auto=update` on line 16 is **left unchanged**.

### Notes

- The `baseline-description` is 28 characters, which keeps it within the 50 character column width so
  Flyway does not truncate it. It matches the `description` already stored in the production baseline row.
- `clean-disabled`, `validate-on-migrate` and `out-of-order` already match the Spring Boot defaults. They are
  stated explicitly so that the intent is visible to a reviewer and to an operator reading the file.
- `spring.flyway.locations` is also the Flyway default. It is stated explicitly to document the expected
  location of future migration files.
- The local `spring.flyway.enabled=false` is belt and braces. `application-prod.properties` is only loaded
  under the `prod` profile, so local development would not pick it up regardless. Making the local intent
  explicit guarantees that no environment accidentally migrates a developer's database.

### Verification

```bash
# Confirm both profiles resolve the intended values
cd backend

# Production profile
java -jar target/backend-0.0.1-SNAPSHOT.jar --spring.profiles.active=prod \
  --spring.datasource.url=jdbc:mysql://localhost:3306/smart_mess_baseline_test \
  --spring.datasource.username=root --spring.datasource.password="$LOCAL_DB_PASSWORD" \
  --help 2>&1 | head -5

# Or, more directly, inspect the effective values at runtime
curl -s http://localhost:8080/actuator/env 2>/dev/null | head -20 || true

# Grep the resolved files
grep -n "flyway\|ddl-auto" src/main/resources/application.properties
grep -n "flyway\|ddl-auto" src/main/resources/application-prod.properties
```

Expected:

- `application.properties`: `ddl-auto=update` unchanged, `spring.flyway.enabled=false` added.
- `application-prod.properties`: `ddl-auto=none`, `spring.flyway.enabled=true`,
  `spring.flyway.baseline-version=0`, `spring.flyway.baseline-on-migrate=true`,
  `spring.flyway.clean-disabled=true`, `spring.flyway.validate-on-migrate=true`,
  `spring.flyway.out-of-order=false`.

### Acceptance criteria

- Local profile keeps `ddl-auto=update` and has Flyway disabled.
- Production profile has `ddl-auto=none` and Flyway enabled with `baseline-version=0`.
- No other property file is touched.

### Risks

- **Profile activation must be verified.** Neither properties file sets `spring.profiles.active`. If the
  Render service does not set `SPRING_PROFILES_ACTIVE=prod`, the production JVM loads `application.properties`
  instead, which means production would run with `ddl-auto=update` and **no Flyway configuration at all**.
  This silently defeats the entire change. Verify the Render environment before deploying, and consider a
  startup assertion that fails fast when the `prod` profile is active but Flyway is disabled.
- **The `db/migration` directory does not exist yet.** Flyway logs an error only when resolved migrations
  exist but are not applied. With zero migration files the location resolves to an empty set and no error is
  raised. Stage 5 creates the directory to make the intent visible.
- **A missing `spring.flyway.baseline-version` silently skips a V1 migration.** Verify the effective value
  in the dry run, not just in the file.

---

## Stage 4: Isolate existing tests from Flyway

### Objective

Ensure that no test mutates a shared database through Flyway, while preserving every existing test
datasource and Hibernate configuration exactly as it is.

### Why this is needed

Both `BackendApplicationTests` and `MenuIntelligenceGeminiIT` resolve to the developer's local `smart_mess`
database, which is non-empty and has no schema history table. With Flyway on the classpath, both would
baseline that database and apply migrations, mutating the developer's working database as a side effect of
running a test.

### File to modify: `backend/src/test/java/com/smartmess/backend/BackendApplicationTests.java`

**Change location:** the `@SpringBootTest(properties = { ... })` block at lines 9 to 14. Append one entry
after the existing `app.cashfree.enabled=false` line:

```java
@SpringBootTest(properties = {
        "app.seed-demo-data=false",
        "app.billing.automation.enabled=false",
        "app.mail.notifications.enabled=false",
        "app.cashfree.enabled=false",
        "spring.flyway.enabled=false"
})
```

This test has no datasource override, so it inherits the default `application.properties` datasource. The
`ddl-auto=update` behaviour it currently relies on is unchanged.

### File to modify: `backend/src/test/java/com/smartmess/backend/service/intelligence/ai/MenuIntelligenceGeminiIT.java`

**Change location:** the `@SpringBootTest(properties = { ... })` block at lines 30 to 44. Insert one entry
after the `spring.jpa.show-sql=false` line, keeping the `spring.*` overrides grouped together:

```java
@SpringBootTest(
        properties = {
                "spring.ai.model.chat=google-genai",
                "spring.jpa.hibernate.ddl-auto=none",
                "spring.jpa.show-sql=false",
                "spring.flyway.enabled=false",

                "app.seed-demo-data=false",
                ...
        }
)
```

The existing `spring.jpa.hibernate.ddl-auto=none` and the `DatabaseGuard` that pins the datasource to
`jdbc:mysql://localhost:3306/smart_mess` are both left unchanged.

### File that requires no change: `BillingWorkerDatabaseIntegrationTest.java`

This test already sets `spring.flyway.enabled=false` on line 46, alongside
`spring.jpa.hibernate.ddl-auto=create-drop` against `smart_mess_worker_test`. Both are preserved. **Do not
modify this file.**

### Verification

```bash
cd backend

# Run the unit test suite
mvn --batch-mode clean test

# Confirm no schema history table was created in the shared local database
mysql -e "SHOW TABLES FROM smart_mess LIKE 'flyway_schema_history';"
# EXPECT: Empty set. A returned row means flyway.enabled=false is missing somewhere.

# Confirm the worker test database is untouched as well
mysql -e "SHOW TABLES FROM smart_mess_worker_test LIKE 'flyway_schema_history';"
# EXPECT: Empty set.

# Run the integration tests (failsafe)
mvn --batch-mode clean verify
# NOTE: BillingWorkerDatabaseIntegrationTest requires the smart_mess_worker_test database:
#   CREATE DATABASE smart_mess_worker_test;
# NOTE: MenuIntelligenceGeminiIT requires a real GEMINI_API_KEY and the local smart_mess
#       database populated with the demo mess (mess_id = 1).
```

### Acceptance criteria

- All three test classes keep their existing datasource and `ddl-auto` values.
- `mvn clean test` passes.
- Neither `smart_mess` nor `smart_mess_worker_test` gains a `flyway_schema_history` table.
- `BillingWorkerDatabaseIntegrationTest.java` is byte-identical to its current state.

### Risks

- **CI runs `mvn --batch-mode clean package -DskipTests`, so CI executes no tests at all.** The failsafe
  plugin binds to `*IT` tests only under `mvn verify`, which CI never reaches. The Flyway change therefore
  has **no automated test signal in CI**. The Stage 6 verification and the manual production checks are the
  only gates. State this explicitly in the pull request so a reviewer knows the automated signal is absent.
- A test that silently mutates a shared local database is easy to miss locally because the mutation is
  invisible in the test output. The `SHOW TABLES` check above is the direct verification.

---

## Stage 5: Prepare migration directory and documentation

### Objective

Create the migration location so Flyway has an explicit, version-controlled home, and update the project
documentation to describe the new schema ownership model.

### Directory to create

```
backend/src/main/resources/db/migration/
```

Add a `.gitkeep` file so the directory is tracked by Git and exists in the build output. The directory must
be present so Flyway's configured location resolves cleanly and so the intended location of future
migrations is visible to a reviewer.

### Migration files

**No `.sql` file is added in this phase.** The directory stays empty apart from the `.gitkeep`.

The first real migration is reserved for the AppSumo licensing work and is introduced separately, after the
Flyway rollout is verified in production.

### File to modify: `README.md`

**Change location:** the "Schema management and deployment" section, line 583.

Current text:

> Production disables demo seeding and uses `spring.jpa.hibernate.ddl-auto=update`. The project does not use
> a migration framework, so Hibernate applies schema changes when the backend starts. Back up the database
> before deploying a release that changes the schema.

Replace it with text that states:

- Flyway now owns the production schema, and Hibernate performs no DDL there.
- Production uses `spring.jpa.hibernate.ddl-auto=none` and `spring.flyway.enabled=true`.
- The pre-Flyway schema is recorded as baseline version `0`.
- Migration files live in `backend/src/main/resources/db/migration/` and are named
  `V<version>__<description>.sql`.
- Local development keeps `spring.jpa.hibernate.ddl-auto=update` with Flyway disabled.
- The backup instruction in the README applies to **future releases that apply real SQL migrations**, and
  becomes mandatory then because MySQL DDL is not transactional. It does **not** gate this deployment, which
  performs no schema change; a schema-only export and an Aiven snapshot remain optional precautions — see
  [Step 3 — Recommended precautions](#step-3-recommended-precautions-optional).
- The existing per-release schema notes for Menu Combination Intelligence remain as the operational record of
  what that release applied.

### Verification

```bash
cd backend

# The directory exists and is tracked
ls -la src/main/resources/db/migration/

# Confirm the build packages the directory
mvn --batch-mode clean package -DskipTests
unzip -l target/backend-0.0.1-SNAPSHOT.jar | grep -i "db/migration"

# Confirm no SQL migration was added
find src/main/resources/db -name "*.sql"
# EXPECT: no output

# Confirm the documentation change
grep -n -A 12 "Schema management and deployment" ../README.md
```

### Acceptance criteria

- `backend/src/main/resources/db/migration/` exists and is tracked by Git.
- No `.sql` file exists under `backend/src/main/resources/db/`.
- `README.md` describes the new schema ownership model and keeps the existing release history notes.

### Risks

- **`mvn clean` removes the target directory but not the source directory.** The `.gitkeep` is required so
  the empty directory survives version control. Without it, the directory disappears on a fresh clone and
  Flyway's configured location does not exist.
- **A stray `.sql` file in this directory would be applied to production on the next deploy.** Verify the
  `find` command above returns nothing before merging.

---

## Stage 6: Application build, test and startup verification

### Objective

Prove the change is correct against a faithful copy of the production database before it reaches production.

### 6.1 Build

```bash
cd backend
mvn --batch-mode clean package -DskipTests
```

### 6.2 Run the unit test suite

```bash
mvn --batch-mode clean test
```

Confirm `BackendApplicationTests.contextLoads()` passes and that no test created a schema history table in
the local databases.

### 6.3 Restore a copy of the production database

This must be done on a development machine. **Do not connect to or modify the production Aiven database from
a development environment.**

```bash
# Take a dump of production and restore it into a scratch database
mysqldump --single-transaction --routines --triggers --events \
  --set-gtid-purged=OFF \
  --host=<aiven-host> --port=<port> --user=<user> --password \
  smart_mess > smart_mess_pre_flyway.sql

mysql --host=localhost --user=root --password -e \
  "CREATE DATABASE smart_mess_baseline_test CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"

mysql --host=localhost --user=root --password smart_mess_baseline_test < smart_mess_pre_flyway.sql
```

An Aiven console snapshot may also be taken as an independent restore point. It is optional, not a
prerequisite.

### 6.4 Catalogue the schema before starting the application

```bash
mysqldump --no-data --skip-comments --skip-add-drop-table \
  smart_mess_baseline_test > before_schema.sql

mysql -N -B -e "SELECT table_name, table_rows FROM information_schema.tables
 WHERE table_schema='smart_mess_baseline_test' ORDER BY table_name;" \
  > before_rowcounts.txt

mysql -N -B -e "SELECT column_name, column_type FROM information_schema.columns
 WHERE table_schema='smart_mess_baseline_test'
   AND table_name='menu_intelligence_analysis_runs'
   AND column_name LIKE '%status%';"
```

The last query confirms the `ENUM` column types that make `ddl-auto=validate` unsuitable in this phase.

### 6.5 Start the application against the restored copy

```bash
export SPRING_PROFILES_ACTIVE=prod
export DB_URL="jdbc:mysql://localhost:3306/smart_mess_baseline_test"
export DB_USERNAME=root
export DB_PASSWORD="<local-root-password>"
export JWT_SECRET="<placeholder-of-sufficient-length>"
export MAIL_FROM="smartmess.app@gmail.com"
export FRONTEND_URL="http://localhost:5173"
export APP_TIME_ZONE="Asia/Kolkata"

# Optional. The application starts without it; email delivery stays
# unavailable until a valid key is set.
export BREVO_API_KEY=""

java -jar target/backend-0.0.1-SNAPSHOT.jar
```

### 6.6 Log assertions

| Expected log line | Meaning |
| --- | --- |
| `Current version of schema defaultdb: 0` | Flyway read the existing version-0 baseline from the history table. |
| `Successfully validated 1 migration (execution time ...)` | The applied baseline marker passed validation. A `BASELINE` marker is a **synthetic** migration type, so Flyway does not expect a matching file on disk. |
| `Schema "defaultdb" is up to date. No migration necessary.` | No migration was pending. This is the expected steady-state line. |
| Expected, and **not** a failure: `Flyway upgrade recommended: MySQL 8.4.11 is newer than this version of Flyway ...` | Flyway 11.7.2 logs this warning because MySQL 8.4.11 is above its tested ceiling of MySQL 8.1. The warning path only logs, so it does **not** prevent Flyway from starting or validating, and it must not be treated as a failed run. See [Known compatibility concern](#known-compatibility-concern-flyway-1172-and-mysql-8411). |
| Must **not** appear: `Successfully baselined schema with version: 0` | The history table already exists, so Flyway skips the entire baseline branch. A baseline message would mean the history table was absent — the opposite of the confirmed production state. |
| Must **not** appear: `Creating Schema History table ...` | The history table already exists; Flyway did not create it. |
| Must **not** appear: `Detected applied migration not resolved locally` | A `BASELINE` marker is synthetic and exempt from this check. This message would mean a real `type = 'SQL'` row is involved. |
| Must **not** appear: `Detected resolved migration not applied to database` | No stray migration file is present. |
| Must **not** appear: `Schema-validation: wrong column type encountered` | Confirms `ddl-auto=none` is in effect, not `validate`. |

> **Note on the disposable-database test.** This stage restores a copy of the production schema into a scratch
> database and runs the application against it. Because the restored copy already contains the `flyway_schema_history`
> table and its baseline row, the run reproduces the **production** path: validation and "up to date", with **no**
> baseline creation. The `Successfully baselined schema with version: 0` assertions that applied to the earlier
> drop-and-rebaseline design no longer describe this test and must not be used as pass criteria.

### 6.7 Database assertions

```sql
-- Exactly one row, and it is the baseline
SELECT installed_rank, version, description, type, script, checksum, success
  FROM smart_mess_baseline_test.flyway_schema_history;

-- EXPECT: installed_rank = 1, version = '0', type = 'BASELINE',
--         description = 'Existing production schema',
--         script = 'Existing production schema',
--         checksum = NULL, success = 1

-- No migration was applied
SELECT COUNT(*) AS applied_sql_migrations
  FROM smart_mess_baseline_test.flyway_schema_history
 WHERE type = 'SQL';
-- EXPECT: 0
```

### 6.8 Structural and data diff

```bash
# Only the new history table may differ
grep -v 'flyway_schema_history' before_schema.sql > before_filtered.sql
mysqldump --no-data --skip-comments --skip-add-drop-table \
  smart_mess_baseline_test > after_schema.sql
grep -v 'flyway_schema_history' after_schema.sql > after_filtered.sql
diff before_filtered.sql after_filtered.sql
# EXPECT: no output. Any difference means an existing table was altered.

# Row counts must be identical
mysql -N -B -e "SELECT table_name, table_rows FROM information_schema.tables
 WHERE table_schema='smart_mess_baseline_test' ORDER BY table_name;" \
  > after_rowcounts.txt
diff before_rowcounts.txt after_rowcounts.txt
# EXPECT: no output
```

### 6.9 Restart idempotency

Stop the application and start it again against the same database. Confirm:

- The log reports the schema is up to date and no migration was necessary.
- `flyway_schema_history` still contains exactly one row.
- The structural and row count diffs are still empty.

### Acceptance criteria

- The application starts successfully against the restored production copy.
- `flyway_schema_history` contains exactly one `BASELINE` row at version 0.
- Zero migrations were applied.
- The schema diff and row count diff are both empty.
- A second startup is a clean no-op.

### Risks

- **A wrong baseline version is invisible in the logs.** The only reliable check is reading
  `flyway_schema_history` directly. Do not rely on the absence of an error message.
- **The restored copy must be verified as complete.** If the dump was partial, the structural diff will pass
  trivially and prove nothing. Confirm the row counts and table list are plausible for production before
  starting.

---

## Stage 7: Final review and implementation report

### Objective

Review the complete change set, confirm scope discipline, and produce a report for approval.

### Steps

1. Review the full diff and confirm that only the intended files changed.
2. Confirm no SQL migration file was introduced.
3. Confirm the production configuration values are exactly as specified.
4. Confirm every existing test datasource and `ddl-auto` value is preserved.
5. Run the build and test suite one final time.
6. Produce the implementation report.

### Review checklist

```bash
# Changed files
git status
git diff --stat
git diff

# Confirm no SQL migration was added
find backend/src/main/resources/db -name "*.sql"
# EXPECT: no output

# Confirm the configuration values
grep -n "flyway\|ddl-auto" backend/src/main/resources/application.properties
grep -n "flyway\|ddl-auto" backend/src/main/resources/application-prod.properties

# Confirm test datasource and ddl-auto values are preserved
grep -rn "spring.datasource.url\|ddl-auto\|spring.flyway.enabled" \
  backend/src/test/java/com/smartmess/backend/BackendApplicationTests.java \
  backend/src/test/java/com/smartmess/backend/service/intelligence/ai/MenuIntelligenceGeminiIT.java \
  backend/src/test/java/com/smartmess/backend/service/impl/BillingWorkerDatabaseIntegrationTest.java

# Confirm BillingWorkerDatabaseIntegrationTest is unchanged
git diff --exit-code \
  backend/src/test/java/com/smartmess/backend/service/impl/BillingWorkerDatabaseIntegrationTest.java

# Final build and test
cd backend && mvn --batch-mode clean package
```

### Expected changed file set

| File | Change |
| --- | --- |
| `backend/pom.xml` | Add `flyway-core` and `flyway-mysql`, no versions. |
| `backend/src/main/resources/application-prod.properties` | `ddl-auto` from `update` to `none`; add the Flyway block. |
| `backend/src/main/resources/application.properties` | Add `spring.flyway.enabled=false`. |
| `backend/src/test/java/com/smartmess/backend/BackendApplicationTests.java` | Add `spring.flyway.enabled=false`. |
| `backend/src/test/java/com/smartmess/backend/service/intelligence/ai/MenuIntelligenceGeminiIT.java` | Add `spring.flyway.enabled=false`. |
| `backend/src/main/resources/db/migration/.gitkeep` | New empty file. |
| `README.md` | Update the schema management section. |

**Not changed:** `BillingWorkerDatabaseIntegrationTest.java`, any file under
`backend/src/main/java/**`, any file under `client/**`, `.github/workflows/ci.yml`.

### Implementation report template

The report after Stage 7 should cover:

1. **Files changed**, with a one-line summary of each change.
2. **Verification results**, stating the outcome of every Stage 6 assertion, including the empty structural
   and row count diffs.
3. **The `flyway_schema_history` contents**, quoted from the verification database.
4. **Production deployment steps**, following the
   [production deployment runbook](#production-deployment-runbook): the single-instance maintenance deploy,
   the optional precautions, the read-only verification of the existing baseline, and the post-deploy manual
   workflow checks. **No schema change is performed.**
5. **Rollback plan**, which is straightforward because the deployment changes nothing in the database:
   revert to the previous image. The existing baseline row is preserved.
6. **Outstanding items**, namely the `ddl-auto=validate` follow-up, the Flyway/MySQL version ceiling, the
   `GEMINI_API_KEY` integration-test credential issue, the mandatory `FRONTEND_URL` production configuration,
   and the future licensing migration. The Brevo startup requirement has been resolved and is no longer
   outstanding.

### Approval gate

Do not commit, push, merge or deploy without explicit approval. Report the completed work and verification
results, then wait for a decision.

---

## Production deployment runbook

This runbook is the executable procedure for deploying the Flyway-enabled application against the
**existing production baseline**. It is written to be followed by an operator during an explicitly approved
maintenance window.

**Scope of the change — there is no schema change.** The production database already contains a correct,
successful Flyway baseline. This procedure **reads** the database and **deploys the application**. It does not
create, alter or drop any table. The 22 existing application tables and all of their data, structure, indexes,
foreign keys and `ENUM` definitions are untouched, and the existing `flyway_schema_history` table and its
baseline row are **preserved exactly as they are**.

> ### ⚠️ The existing baseline must be preserved
>
> **The production `flyway_schema_history` table contains exactly one successful version-0 `BASELINE` row,
> and that row is the only record that the 22 application tables are managed by Flyway.**
>
> **Do not drop it. Do not truncate it. Do not delete or modify the baseline row. Do not run `flyway repair`
> against it.** A `DROP TABLE` would destroy the schema-management metadata and return the database to the
> "non-empty schema with no history table" state, which is precisely the failure this rollout exists to
> resolve.
>
> The earlier version of this plan described a *drop-and-rebaseline* procedure. That procedure is **obsolete
> and non-executable**: the production database was already inspected and **already had a valid baseline in
> place** when it was inspected. This project did **not** execute that procedure against production. See
> [Obsolete procedure — drop-and-rebaseline (historical, do not execute)](#obsolete-procedure-drop-and-rebaseline-historical-do-not-execute).

**Owner-confirmed data-loss position.** The owner of Smart Mess has explicitly confirmed that:

- Smart Mess is **not currently in production use**.
- Existing application **data may be lost**.
- Starting from a **fresh database** would be acceptable.

Because this deployment performs **no schema change at all**, the data-loss position is not exercised. A
schema-only export remains a cheap, optional precaution before the deploy — see
[Step 3 — Recommended precautions](#step-3-recommended-precautions-optional).

### Step 1 — Pre-deployment checks

All checks must pass before the maintenance window is entered. If any check fails, stop and resolve it first.

| # | Check | How | Expected |
|---|-------|-----|----------|
| 1 | Branch is ready and pushed | `git log --oneline -1 origin/feature/flyway-schema-migration` | `9412de0 docs: finalize Flyway compatibility guidance` (or a descendant) |
| 2 | Production profile activation is confirmed | Inspect the Render service environment for `SPRING_PROFILES_ACTIVE=prod` | Value is exactly `prod`. **Previously confirmed in Render, but not rechecked during the documentation work — recheck it now.** This cannot be verified from the repository. |
| 3 | Production Flyway config is correct | `backend/src/main/resources/application-prod.properties` | `spring.flyway.enabled=true`, `baseline-on-migrate=true`, `baseline-version=0`, `clean-disabled=true`, `validate-on-migrate=true`, `out-of-order=false`, and `spring.jpa.hibernate.ddl-auto=none` |
| 4 | Local Flyway remains disabled | `backend/src/main/resources/application.properties` | `spring.flyway.enabled=false` and `spring.jpa.hibernate.ddl-auto=update` |
| 5 | No SQL migration is present yet | `ls backend/src/main/resources/db/migration/` | Only `.gitkeep`. **No `.sql` file.** The baseline must be a no-op migration-wise. |
| 6 | Aiven MySQL privileges are sufficient | Inspect the grants for the application user in the target schema | `CREATE` and `ALTER` granted, plus the routine DDL privileges a migration needs (`INDEX`, `REFERENCES`). **`DROP` is not required for this deployment**, which performs no schema change; it is required only by a future migration that drops an object. **Previously confirmed for `avnadmin`, but not rechecked during the documentation work — recheck the grants now.** |
| 7 | Single instance is achievable | Render service instance count | Scaled to **1** instance for the window |
| 8 | **`FRONTEND_URL` is set to the real deployed frontend URL** | Inspect the Render service environment for `FRONTEND_URL` | **Mandatory.** A real `https://` origin for the deployed frontend. **Not** `http://localhost:5173`, **not** a placeholder, **not** empty. An unset value fails application startup with an unresolved-placeholder error. See [Mandatory production configuration: `FRONTEND_URL`](#mandatory-production-configuration-frontend_url). |
| 9 | The known MySQL version warning is understood | See [Known compatibility concern](#known-compatibility-concern-flyway-1172-and-mysql-8411) | Acknowledged. Flyway 11.7.2 warns against MySQL 8.4.11 because 8.4.11 is above its tested ceiling. **Expected, non-fatal, and not a deployment failure.** |
| 10 | *Optional:* schema-only export taken | `mysqldump --no-data` | **Not required.** Recommended as a precaution, not a blocker. See [Step 3](#step-3-recommended-precautions-optional). |
| 11 | *Optional:* Aiven snapshot taken | Aiven console | **Not required.** Recommended as a precaution, not a blocker. See [Step 3](#step-3-recommended-precautions-optional). |
| 12 | *Optional:* `BREVO_API_KEY` set | Inspect the Render service environment | **Not required.** The application starts without it and email delivery is simply unavailable. Set a valid key if email should work. See [Resolved issue: the Brevo startup requirement has been removed](#resolved-issue-the-brevo-startup-requirement-has-been-removed). |

### Step 2 — Record the pre-deploy state

Capture the current state so the post-deploy verification has a reference to compare against.

```sql
-- Record the exact list of tables that exist before the deploy.
SELECT table_name, table_rows
  FROM information_schema.tables
 WHERE table_schema = DATABASE()
 ORDER BY table_name;

-- Confirm the history table exists and record its contents. This MUST show
-- exactly one successful version-0 BASELINE row.
SELECT installed_rank, version, description, type, script, checksum, installed_by, installed_on,
       execution_time, success
  FROM flyway_schema_history
 ORDER BY installed_rank;

-- Record the row count of every application table.
SELECT 'mess_owners' AS t, COUNT(*) AS c FROM mess_owners
UNION ALL SELECT 'customers', COUNT(*) FROM customers
UNION ALL SELECT 'mess_settings', COUNT(*) FROM mess_settings
UNION ALL SELECT 'bills', COUNT(*) FROM bills
UNION ALL SELECT 'menu_intelligence_analysis_runs', COUNT(*) FROM menu_intelligence_analysis_runs;

-- Capture the exact DDL of the two tables most sensitive to the Hibernate ENUM handling.
SHOW CREATE TABLE menu_intelligence_analysis_runs;
SHOW CREATE TABLE mess_settings;
```

Save this output outside the repository. It is the reference for step 8's structural comparison.

### Step 3 — Recommended precautions (optional)

**Neither of the precautions in this step is a deployment blocker.** This deployment performs **no schema
change**: it starts the application against an already-baselined database. The 22 application tables and the
`flyway_schema_history` table are all read-only participants.

Taking a precaution is still cheap insurance against an unforeseen outcome, and it costs minutes. It is
recommended, not required.

#### Precaution A — Schema-only export (recommended)

A schema-only export captures the structure of all 22 application tables without any data. It is the
recommended precaution because it is fast, small, and is sufficient to re-create the schema if the existing
tables are ever lost.

```bash
mysqldump \
  --host=<aiven-host> \
  --port=<aiven-port> \
  --user=<app-user> \
  --password \
  --no-data \
  --routines \
  --triggers \
  --set-gtid-purged=OFF \
  > smart_mess_prod_schema_YYYYMMDD_HHMM.sql
```

Verify it was produced:

```bash
ls -lh smart_mess_prod_schema_YYYYMMDD_HHMM.sql
grep -c "^CREATE TABLE" smart_mess_prod_schema_YYYYMMDD_HHMM.sql   # expect 22 or 23
```

> Do not paste passwords or connection URLs into chat, ticket systems or source control. Use `--password`
> without a value so the client prompts interactively, or use `--defaults-extra-file` with a file outside the
> repository whose permissions are restricted.

**A full schema-and-data backup with a restore test is not required.** It remains a reasonable option for an
operator who prefers maximum assurance, and it is trivially produced by removing `--no-data` from the command
above. It is simply not a gate on this deployment.

#### Precaution B — Aiven snapshot (optional)

An Aiven console snapshot of the `defaultdb` service is a fast restore path if the change ever has to be
undone. It is **optional** for the same reason as Precaution A. Record the snapshot ID if one is taken.

#### If no precaution is taken

Proceeding without either precaution is acceptable under the owner's confirmed data-loss position. In that
case the recovery path if the procedure goes wrong is to recreate the schema from scratch — which the owner
has confirmed is acceptable — or to restore from a snapshot taken at some later point.

> **The operator may proceed to step 4 once the pre-deployment checks in step 1 have passed.**

### Step 4 — Verify the existing baseline (read-only)

**This step reads the database. It does not modify anything.** Run these queries as often as needed.

```sql
-- Does the history table exist?
SHOW TABLES LIKE 'flyway_schema_history';

-- Full contents. This MUST return exactly one successful version-0 BASELINE row.
SELECT installed_rank, version, description, type, script, checksum, installed_by, installed_on,
       execution_time, success
  FROM flyway_schema_history
 ORDER BY installed_rank;

-- Row count. This MUST be 1.
SELECT COUNT(*) AS rows_in_history FROM flyway_schema_history;

-- No SQL migration may have been applied yet. This MUST be 0.
SELECT COUNT(*) AS sql_migrations_applied
  FROM flyway_schema_history
 WHERE type = 'SQL';

-- No failed entries may exist. This MUST be 0.
SELECT COUNT(*) AS failed_rows
  FROM flyway_schema_history
 WHERE success = 0;
```

**Decision gate.** The deploy in step 5 may proceed when **all** of the following hold:

- `SHOW TABLES LIKE 'flyway_schema_history';` returns one row — the table **exists**.
- `SELECT COUNT(*) ... FROM flyway_schema_history;` returns `1` — exactly one row.
- That row has `type = 'BASELINE'`, `version = '0'`, `description = 'Existing production schema'`,
  `script = 'Existing production schema'`, `success = 1`, and `checksum = NULL`.
- The `type = 'SQL'` count is `0` and the `success = 0` count is `0`.

| Observed | Action |
|----------|--------|
| **Table exists with exactly one successful version-0 `BASELINE` row** | **This is the confirmed production state. Proceed to step 5 and deploy.** |
| Table exists with one `BASELINE` row whose `version` is not `0` | **Stop.** `baseline-version=0` in `application-prod.properties` no longer matches the stored baseline. Reconcile the configuration with the stored version before deploying — a mismatch here decides whether a future V1 runs. |
| Table exists with one `BASELINE` row whose `success` is `0` | **Stop.** A failed baseline marker will fail startup validation. Do **not** run `flyway repair` to "fix" it; escalate and re-plan. |
| Table exists with additional `type = 'SQL'` rows | **Stop.** A migration has already been applied, which contradicts the assumption that no migration exists yet. Review what was applied before deploying a new image. |
| Table does not exist | **Stop and re-plan.** The confirmed production state says it exists. If it is genuinely absent, `baseline-on-migrate=true` would create it on startup and baseline at version 0 — but the premise of this runbook is wrong, so verify the connection target first. |
| Table exists and is empty | **Stop and re-plan.** An empty history table causes Flyway to fail with `Unable to baseline schema history table ... as it already exists, and is empty`. This is the state the obsolete drop-and-rebaseline procedure addressed; see [Obsolete procedure](#obsolete-procedure-drop-and-rebaseline-historical-do-not-execute). |

### Step 5 — Deploy the Flyway-enabled application

1. **Confirm the target commit.** The deployed image must be built from
   `feature/flyway-schema-migration` at `9412de0` or a descendant that contains it.
2. **Confirm one instance is running.** No two instances may run Flyway concurrently. Flyway serializes
   migrations through a schema-history lock and a MySQL advisory lock, but a single instance is simplest and
   safest without concurrency.
3. **Trigger the deploy** from Render and watch the logs.
4. **Watch for these log lines**, in this order:

   ```
   Flyway: Schema "defaultdb" is up to date. No migration necessary.
   ```

   This is the **only** expected Flyway migration line. The baseline message
   (`Successfully baselined schema with version: 0`) **must not appear**, because the history table already
   exists: Flyway 11.7.2 guards the entire baseline branch with `if (!schemaHistory.exists())`, so the
   baseline block is skipped and `baseline-on-migrate=true` is never consulted.

   Two other lines confirm the mechanism:

   ```
   Flyway: Current version of schema defaultdb: 0
   Flyway: Successfully validated 1 migration (execution time ...)
   ```

   The first shows Flyway read the existing version-0 baseline; the second shows the applied baseline passed
   validation. A `BASELINE` marker is a **synthetic** migration type, so Flyway does not expect a matching
   file on disk and does not report *"Detected applied migration not resolved locally"*.
5. **A startup failure is safe.** Flyway validates before Hibernate starts, and Hibernate runs with
   `ddl-auto=none`, so no existing table is touched by a failed boot. The baseline row is also left untouched.
6. **The application must start successfully.** Reaching "Started BackendApplication" is a separate criterion
   from the Flyway lines. A missing `FRONTEND_URL` fails startup with an unresolved-placeholder error while
   the Flyway lines have already been logged, leaving the service down. Confirm the startup completed, not
   just that Flyway was happy.

> ### ⚠️ Expected warning: the MySQL 8.4.11 compatibility notice
>
> Flyway 11.7.2 emits one warning at startup against MySQL 8.4.11:
>
> ```
> Flyway upgrade recommended: MySQL 8.4.11 is newer than this version of Flyway and support has not been tested.
> The latest supported version of MySQL is 8.1.
> ```
>
> **This warning is expected. Do not treat it as a deployment failure, and do not roll back because of it.**
>
> The warning path only logs. It cannot prevent Flyway from starting, from validating the existing baseline,
> or from applying a future migration. MySQL 8.4.11 is above the version ceiling Flyway 11.7.2 has tested,
> which is why the notice appears.
>
> **The actual success criteria for this deploy are:**
>
> 1. `Schema "defaultdb" is up to date. No migration necessary.`
> 2. `Started BackendApplication`
> 3. Exactly one successful baseline row in `flyway_schema_history`, unchanged from the pre-deploy
>    capture, verified in [step 6](#step-6-verify-the-baseline-record-is-unchanged) and
>    [step 7](#step-7-verify-that-no-sql-migration-ran).
>
> The absence of warnings is **not** a success criterion. See
> [Known compatibility concern](#known-compatibility-concern-flyway-1172-and-mysql-8411) for the full assessment
> and the decision to retain Flyway 11.7.2 for this deployment.

### Step 6 — Verify the baseline record is unchanged

```sql
SELECT installed_rank, version, description, type, script, checksum, installed_by, installed_on,
       execution_time, success
  FROM flyway_schema_history
 ORDER BY installed_rank;
```

**Expected — exactly one row, identical to the pre-deploy capture in step 2:**

| Column | Expected value | Provenance |
|--------|----------------|------------|
| `installed_rank` | `1` | Confirmed by inspection of the live production database. |
| `version` | `0` | Confirmed by inspection. Matches `spring.flyway.baseline-version=0` in `application-prod.properties`. |
| `description` | `Existing production schema` | Confirmed by inspection. Matches `spring.flyway.baseline-description=Existing production schema` in `application-prod.properties`. |
| `type` | `BASELINE` | Confirmed by inspection. |
| `script` | `Existing production schema` | Confirmed by inspection. A baseline marker is synthetic and has no script file, so this column carries a descriptive label rather than a filename. |
| `checksum` | `NULL` | A baseline marker is synthetic, so it has no checksum. |
| `installed_by` | `avnadmin` | Confirmed by inspection — the Aiven user that owns the schema. |
| `success` | `1` | Confirmed by inspection. |

Row count must be exactly `1`:

```sql
SELECT COUNT(*) AS total_rows FROM flyway_schema_history;   -- expect 1
```

> **If the row differs from the table above, do not proceed and do not "correct" it by hand.** The
> `version`, `description` and `type` values are fixed by the production configuration, so a mismatch means
> the `prod` profile did not load, or a different Flyway code path ran. Stop and investigate. The
> **essential** criteria that must hold regardless are:
>
> - exactly one row,
> - `type = 'BASELINE'`,
> - `version = '0'`,
> - `success = 1`,
> - zero rows with `type = 'SQL'`,
> - zero rows with `success = 0`.
>
> `description` and `script` are informational for the go/no-go decision, but a `description` other than
> `Existing production schema` is a strong signal that `application-prod.properties` was not the source of
> the configuration.

### Step 7 — Verify that no SQL migration ran

```sql
-- No SQL migration may have been applied. This MUST be 0.
SELECT COUNT(*) AS sql_migrations_applied
  FROM flyway_schema_history
 WHERE type = 'SQL';

-- Only the baseline marker may exist. This MUST be 1.
SELECT COUNT(*) AS baseline_rows
  FROM flyway_schema_history
 WHERE type = 'BASELINE' AND version = '0' AND success = 1;

-- No failed entries may exist. This MUST be 0.
SELECT COUNT(*) AS failed_rows
  FROM flyway_schema_history
 WHERE success = 0;
```

Additionally, confirm the 22 application tables are structurally identical to the pre-deploy capture from
step 2. Re-run the same `SHOW CREATE TABLE` statements and diff them against the saved output:

```sql
SHOW CREATE TABLE menu_intelligence_analysis_runs;
SHOW CREATE TABLE mess_settings;
```

The `ENUM` status columns and `analysis_period_days` must be intact and byte-identical to the step 2 capture.

### Step 8 — Verify data integrity and run the manual workflow checks

1. **Row counts.** Re-run the step 2 row-count query. Every application table must have the same count as
   before, except `mess_settings`, which may gain one row per mess that lacked a configuration — this is
   pre-existing `DemoDataLoader` behaviour on every boot, not a Flyway effect.
2. **Manual workflow checks**, the same set recorded in the README for the Menu Combination Intelligence
   release:
   - Owner login and dashboard load.
   - Owner creates a mess and generates the customer registration link.
   - Customer registration, owner approval, then customer login.
   - Publish a menu and record a meal response.
   - Generate a bill and record a payment.
   - Menu Insights statistics and AI views render.

### Step 9 — Restore normal scaling

Scale the backend back to its normal instance count and confirm a subsequent deploy is a clean no-op: the
history table still holds exactly one row, and Flyway reports "up to date. No migration necessary."

### Rollback

**This deployment changes nothing in the database.** The 22 application tables are not modified, and the
existing `flyway_schema_history` table and its baseline row are preserved exactly as they were. There is
therefore **no database rollback to perform**.

**Scope of this rollback.** This section covers a **failed or unwanted deploy** — the case where the new image
must be withdrawn. It does **not** cover a partially applied SQL migration; see
[Failure handling](#failure-handling) for that case, which is materially different.

**To roll back:**

1. Revert the Render deploy to the previous image. That image has no Flyway dependency and runs with
   `ddl-auto=update`, so it starts normally against the unchanged schema.
2. Nothing else. **Do not drop `flyway_schema_history`** — the baseline row is the only record that the 22
   application tables are Flyway-managed, and dropping it would leave the database in the "non-empty schema
   with no history table" state, which is precisely the failure this rollout exists to resolve.
3. No application data is lost, because no existing table was modified.

> **Do not run `flyway repair` as a rollback step.** `repair` realigns the history metadata against the
> migration files on disk. With no migration files present, it could mark the existing baseline row as
> deleted, leaving Flyway believing the schema is unmanaged. The baseline row is already correct and needs
> no repair.

**To roll back to a pre-deploy snapshot** (only if the schema itself became corrupted by an unrelated cause):
restore the Aiven snapshot or the schema-only export from step 3, if one was taken. This is a full-database
operation and requires its own authorization. If no precaution was taken, the fallback is to recreate the
schema from scratch, which the owner has confirmed is acceptable.

> **Important:** the rollback above withdraws the *deploy*. It cannot undo a partially executed SQL
> migration, because MySQL DDL is not transactional and the partially applied changes are already committed
> to the database. A failed migration requires the separate procedure in [Failure handling](#failure-handling),
> not this one.

### Failure handling

| Symptom | Cause | Action |
|---------|-------|--------|
| Flyway logs `Unable to baseline schema history table ... as it already exists, and is empty` | The history table is present but empty, so Flyway's baseline branch was skipped and it refused to proceed | Stop and re-run step 4. The confirmed production state has one baseline row, so this means the row was removed. Escalate and re-plan — **do not** manually insert a baseline row, and do not drop the table. |
| Flyway logs `Found non-empty schema(s) ...` but no baseline row exists | The history table was absent but the schema was detected as non-empty by another path, or `baseline-on-migrate` did not apply | Stop. Confirm `SPRING_PROFILES_ACTIVE=prod` and that the prod properties file was actually loaded (check the Spring Boot `--debug` condition report). |
| Flyway logs `Detected applied migration not resolved locally` | A migration file recorded in the history table is missing from `db/migration/`. A `BASELINE` marker is **synthetic** and is exempt from this check, so this message means a real `type = 'SQL'` row is involved | Stop. Inspect the history table. If a genuine migration row is unresolved, restore the file or escalate — **do not** run `flyway repair` without first understanding what it would remove. |
| Startup fails with `SchemaManagementException` or a `validate` error | The `prod` profile did not activate, so Hibernate ran with `ddl-auto=update` or `validate` | Stop. Confirm profile activation. Revert the deploy if needed. |
| Startup fails with `Could not resolve placeholder 'FRONTEND_URL'` | **`FRONTEND_URL` is not set in the Render environment.** It has no default in `application-prod.properties`, so the placeholder cannot be resolved. The Flyway validation has already succeeded by this point. | Set `FRONTEND_URL` to the real deployed frontend URL and redeploy. See [Mandatory production configuration: `FRONTEND_URL`](#mandatory-production-configuration-frontend_url). Do **not** treat this as a Flyway failure. |
| Startup fails with `Brevo API key is required.` | This message can no longer occur. The startup requirement was removed; the key is now validated per send. | No action — see [Resolved issue: the Brevo startup requirement has been removed](#resolved-issue-the-brevo-startup-requirement-has-been-removed). If email is not working at runtime, the log will show a caught `EmailConfigurationException` instead, which does **not** affect startup. |
| A migration failed partway and the schema is in an inconsistent state | **MySQL DDL is not transactional** — the statements that ran before the failure are already committed, and no rollback occurred | **Do not run `flyway repair` first.** Follow the [partial DDL recovery procedure](#partial-ddl-recovery-procedure) below: inspect the schema, correct it manually or restore from a schema export or snapshot if one was taken, and only then realign the history metadata. Never use `flyway clean`. |
| A migration failed with a checksum mismatch | An applied migration file was edited | Restore the original file content. `validate-on-migrate=true` deliberately blocks startup here. |
| A migration is recorded as failed in the history table (`success = 0`) | The migration errored after the history row was written | The schema must be inspected and corrected **first** (see below). Only after the schema is confirmed correct should `flyway repair` be run to remove the failed entry. |

### Partial DDL recovery procedure

MySQL does **not** support transactional DDL. `MySQLDatabase.supportsDdlTransactions()` returns `false` in
Flyway 11.7.2, which means a failed migration leaves the schema in whatever state the successful statements
before the failure produced. MySQL auto-commits each DDL statement, so those changes are **permanent** — there
is no transaction to roll back.

**`flyway repair` does not undo anything.** It operates purely on Flyway's own metadata in
`flyway_schema_history`. Specifically it:

- removes failed migration entries,
- removes entries for migrations that are no longer present on the filesystem,
- realigns checksums of modified migration files,
- and marks missing migrations as deleted.

It **does not** create, alter, or drop any application table, column, index or constraint. Running it against
a half-migrated schema therefore leaves the schema exactly as broken as it was, while making Flyway believe
the history is clean — which is *worse* than the original failure, because the next startup will skip
migrations that were never actually applied.

**The correct order is: inspect → correct the schema → repair the metadata → redeploy.** Never repair first.

#### Step 1 — Stop and assess

1. Stop the deploy. Do not let the application retry, and do not start a second instance.
2. Take an immediate export of the current (possibly damaged) state, so the damage is preserved for
   diagnosis. A schema-only export is sufficient for this purpose:

   ```bash
   mysqldump --host=<aiven-host> --port=<aiven-port> --user=<app-user> --password \
     --no-data --routines --triggers --set-gtid-purged=OFF \
     > smart_mess_damaged_schema_YYYYMMDD_HHMM.sql
   ```

3. Identify the failing migration from the application log and read its full SQL content.

#### Step 2 — Inspect what actually applied

Compare the current schema against the step 2 pre-change capture and against the migration's own statements.

```sql
-- What does Flyway currently believe?
SELECT installed_rank, version, description, type, script, checksum, installed_on, success
  FROM flyway_schema_history
 ORDER BY installed_rank;

-- Which migrations are recorded as failed?
SELECT * FROM flyway_schema_history WHERE success = 0;

-- Current object inventory for comparison against the step 2 capture.
SELECT table_name, table_rows
  FROM information_schema.tables
 WHERE table_schema = DATABASE()
 ORDER BY table_name;

-- Inspect the specific objects the migration touched.
SHOW CREATE TABLE <table_altered_by_the_migration>;
SHOW INDEX FROM <table_altered_by_the_migration>;
```

Determine, for each statement in the failed migration, whether it took effect. A migration with several
statements may have applied its first two and failed on the third, leaving a schema that matches **neither**
the pre-migration state nor the intended post-migration state.

#### Step 3 — Correct the schema

Choose one of the following:

- **Manual correction.** Write the corrective SQL by hand so the schema reaches the intended end state. This
  is the correct choice when the missing change is small, well understood, and verifiable. Write the
  corrective statements explicitly; do not re-run the original migration file blindly, because its statements
  are not idempotent and re-running the ones that already succeeded will fail or corrupt the schema.
- **Restore from a schema export or snapshot.** Restore the schema-only export or the Aiven snapshot from step
  3, if one was taken, and re-apply the deployment from the beginning. This is the correct choice when the
  partial state cannot be confidently reconciled, when the migration contained destructive statements, or when
  data was written to the half-migrated schema. A schema-only export restores the structure; recreating the
  application data afterwards is acceptable because the application is not actively used in production.
- **Revert to the previous image first.** If the migration is not yet needed, revert the deploy, correct or
  restore the schema, and re-apply later under a fresh, reviewed plan.

#### Step 4 — Only now, repair the metadata

Once the schema is confirmed to be in the intended state, realign Flyway's history table:

```sql
-- Remove the failed migration entry, then re-align checksums and missing entries.
-- The WHERE clause matches ONLY failed entries. The successful version-0
-- BASELINE row has success = 1 and is therefore never selected.
DELETE FROM flyway_schema_history WHERE success = 0;
```

> **⚠️ `flyway repair` must never be used to "fix" the baseline row.** The successful version-0 `BASELINE` row
> is already correct and needs no repair. `repair` realigns the history metadata against the migration files
> on disk; with no migration files present, it could mark the baseline row as deleted, leaving Flyway
> believing the schema is unmanaged. `repair` is a tool for **failed migrations**, not for the baseline.

In practice this is performed by the Flyway CLI's `repair` command against the production database, which
performs the equivalent metadata realignment. Because it is a write operation against production, it must be
run under the same authorization discipline as the rest of this runbook, and only after step 3.

Verify the history table afterwards:

```sql
SELECT installed_rank, version, description, type, script, checksum, success
  FROM flyway_schema_history
 ORDER BY installed_rank;
```

#### Step 5 — Redeploy and re-verify

Redeploy as a single instance and re-run the runbook's verification steps (7, 8 and 9) from scratch. The
baseline row must still be the only `BASELINE` entry, and the count of `type = 'SQL'` rows must match the
number of migrations that have genuinely been applied.

> **Never use `flyway clean`.** It drops every object in the schema — all 22 application tables and all data —
> and is not a recovery mechanism. `spring.flyway.clean-disabled=true` is set in the production configuration
> specifically to prevent this. There is no scenario in this runbook that calls for it.

### Operational notes

- **MySQL DDL is not transactional.** A failed migration leaves partial changes applied, and those changes are
  already committed — MySQL auto-commits each DDL statement, so there is nothing to roll back. Correct the
  schema first, then realign the history metadata; `flyway repair` alone does **not** undo the DDL. See
  [Partial DDL recovery procedure](#partial-ddl-recovery-procedure). Take a fresh schema export before
  applying any real SQL migration to production.
- **Never enable `flyway clean`.** It drops every object in the schema — all 22 application tables and all
  data — and is not a recovery mechanism. `spring.flyway.clean-disabled=true` is set in the production
  configuration specifically to prevent this.
- **Never edit an applied migration.** `validate-on-migrate` will fail startup on a checksum mismatch. Write
  a new migration instead.
- **The application writes to the database on every boot.** `DemoDataLoader` calls
  `initializeRequiredConfiguration()` in every environment, which inserts a `mess_settings` row for any mess
  that lacks one. This is pre-existing behaviour and is unaffected by the Flyway change, but it means a
  production boot is not read-only.
- **Render builds inside Docker.** The Maven build resolves dependencies from Maven Central inside the
  container and does not use the local Maven cache.
- **The production baseline exists and must never be dropped.** The production database was inspected and
  already contained a successful version-0 `BASELINE` row. The history table is the source of truth for
  schema management and must never be dropped — doing so would make Flyway re-baseline an already-migrated
  schema. See [Obsolete procedure](#obsolete-procedure-drop-and-rebaseline-historical-do-not-execute).

---

## Obsolete procedure — drop-and-rebaseline (historical, do not execute)

> ### ⛔ OBSOLETE — DO NOT EXECUTE
>
> **This section records a procedure that was designed earlier in the project and is no longer part of the
> deployment. It is retained only for historical accuracy.**
>
> - **The production database was never put through this procedure by this project.** When the production
>   database was inspected, it **already contained** a valid, successful version-0 `BASELINE` row. No
>   `DROP TABLE` was executed against production by this work.
> - **The destructive statement has been removed from the active runbook.** The current procedure is
>   [Step 4 — Verify the existing baseline](#step-4-verify-the-existing-baseline-read-only) and
>   [Step 5 — Deploy the Flyway-enabled application](#step-5-deploy-the-flyway-enabled-application).
> - **Do not run anything in this section.** Running it against the current production database would
>   **destroy the only valid baseline** and return the database to the "non-empty schema with no history
>   table" state.

### What the procedure was

The earlier design assumed the production `flyway_schema_history` table existed but was **empty**, which
suppresses Flyway's automatic baselining (the entire baseline branch in Flyway 11.7.2 is guarded by
`if (!schemaHistory.exists())`, so `baseline-on-migrate=true` is never consulted when the table is present).
The proposed remedy was to drop the empty table so that Flyway would recreate and baseline it at version 0 on
the next startup.

**That premise turned out to be false.** The production table was not empty — it held one successful baseline
row — so the remedy was unnecessary and would have been destructive. The active runbook reflects the real
state.

### Why the mechanical detail is still worth recording

The Flyway 11.7.2 behaviour that motivated the original design remains true and is the reason the current
runbook's decision gate is written the way it is:

| Production state | Flyway 11.7.2 behaviour |
|---|---|
| History table **absent**, schema non-empty | `baseline-on-migrate=true` baselines at version 0. |
| History table **present and empty** | Baseline branch skipped → `Unable to baseline schema history table ... as it already exists, and is empty`. Startup fails. |
| History table **present with a successful baseline row** | Baseline branch skipped → validation succeeds → `Schema "defaultdb" is up to date. No migration necessary.` |

The third row is the **confirmed production state**, and it is the only one that needs to work.

---

## Deployment readiness checklist

The rollout is **not complete** until every item below is checked off. Items marked **BLOCKER** must be
resolved before the production deployment is attempted; the others must be resolved or explicitly accepted
with a recorded decision.

### Blockers — must be resolved before deploying

| # | Item | Status | How to resolve |
|---|------|--------|----------------|
| B1 | ~~**Explicit production authorization for the `DROP TABLE flyway_schema_history`**~~ → **No longer required — the drop was removed from the runbook** | ☑ **Resolved — obsolete** | The drop-and-rebaseline procedure was removed when the production database was inspected and found to **already have** a valid version-0 `BASELINE` row. The active runbook performs **no schema change**, so there is no destructive statement left to authorize. The obsolete procedure is retained only as a non-executable historical record — see [Obsolete procedure](#obsolete-procedure-drop-and-rebaseline-historical-do-not-execute). |
| B2 | ~~A verified, restorable backup of the production database~~ → **Optional precaution: schema-only export and/or Aiven snapshot** | ➖ **No longer a blocker — optional** | The owner has confirmed Smart Mess is not in production use, that existing data may be lost, and that a fresh database is acceptable. This deployment performs no schema change at all, so the exposure is lower still. Runbook step 3 documents a **schema-only export** (`mysqldump --no-data`) and an **Aiven snapshot** as recommended but optional precautions. Neither gates the deployment. |
| B3 | **`SPRING_PROFILES_ACTIVE=prod` confirmed in Render** | ☑ **Previously confirmed** — final pre-deployment recheck required | This was confirmed manually in Render at an earlier point. It was **not** rechecked during the documentation work that produced this plan, and it cannot be verified from the repository. **Recheck immediately before the window**, because the value may have changed since. If it is unset, the `prod` properties file never loads and Flyway stays disabled in production. |
| B4 | **Aiven MySQL privileges confirmed for `CREATE` and `ALTER`** | ☑ **Previously confirmed** — final pre-deployment recheck required | The `avnadmin` user was previously confirmed to hold `CREATE` and `DROP`. **This deployment needs no `DROP`** — it changes no schema — but a future versioned migration does. The privileges a normal migration requires are `CREATE` and `ALTER` (plus `INDEX` and `REFERENCES` for constraint and index work); `DROP` is required only by a migration that drops an object. **Recheck the grants immediately before the window.** If `CREATE` or `ALTER` is missing, a future migration would fail and the deployment must be rescheduled. |
| B5 | ~~**`BREVO_API_KEY` present in the Render environment**~~ → **No longer required for startup** | ☑ **Resolved — not a deployment blocker** | The startup requirement has been removed. `EmailServiceImpl` no longer fails at construction when the key is missing or blank; the key is validated before each send instead, so the application starts with or without it. **Email delivery remains unavailable without a valid key** — sends fail with a clear `EmailConfigurationException` that the existing callers catch and log, so the surrounding business operation still succeeds. See [Resolved issue: Brevo startup requirement](#resolved-issue-the-brevo-startup-requirement-has-been-removed). Setting a valid `BREVO_API_KEY` in Render is still recommended so that email actually works, but it no longer gates the deployment. |
| B6 | **Single-instance scaling confirmed for the window** | ☐ Outstanding | Scale the backend to one instance so no two instances run Flyway concurrently. |
| B7 | **`FRONTEND_URL` set to the real deployed frontend URL in the Render environment** | ☐ Outstanding | **Mandatory.** `application-prod.properties` sets `app.frontend.url=${FRONTEND_URL}` with **no default**, so an unset or placeholder value fails application startup with an unresolved-placeholder error. It must be the real deployed frontend origin (for example `https://<the deployed frontend host>`), not `http://localhost:5173` and not a placeholder. Registration and password-reset links are built from this value — see [Mandatory production configuration: `FRONTEND_URL`](#mandatory-production-configuration-frontend_url). |

### Verification items — checked during the deployment window

| # | Item | Expected result | Verified |
|---|------|-----------------|----------|
| V1 | History table exists before the deploy | One row from `SHOW TABLES LIKE 'flyway_schema_history'` | ☐ |
| V2 | History table holds exactly one row before the deploy | `SELECT COUNT(*) ... FROM flyway_schema_history` = `1` | ☐ |
| V3 | The baseline row is the confirmed one | `type='BASELINE'`, `version='0'`, `description='Existing production schema'`, `script='Existing production schema'`, `success=1` | ☐ |
| V4 | The 22 application tables are all present | `SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name NOT LIKE 'flyway%'` = `22`, matching the step 2 capture | ☐ |
| V5 | Flyway reports the schema is up to date | Log line `Schema "defaultdb" is up to date. No migration necessary.` | ☐ |
| V6 | Exactly one history row, unchanged by the deploy | Exactly one row with `type='BASELINE'`, `version='0'`, `success=1` (expected: `installed_rank=1`, `description='Existing production schema'`, `script='Existing production schema'`, `checksum=NULL`, `installed_by='avnadmin'`) — **identical to the pre-deploy capture** | ☐ |
| V7 | No SQL migration was applied | `SELECT COUNT(*) ... WHERE type='SQL'` = `0` | ☐ |
| V8 | No failed history rows | `SELECT COUNT(*) ... WHERE success=0` = `0` | ☐ |
| V9 | Schema structurally unchanged | `SHOW CREATE TABLE` output for `menu_intelligence_analysis_runs` and `mess_settings` byte-identical to the step 2 capture; `ENUM` columns and `analysis_period_days` intact | ☐ |
| V10 | Data intact | Row counts match the step 2 capture (allowing for the pre-existing `DemoDataLoader` `mess_settings` insert). Data loss is acceptable under the owner's confirmed position, but unexpected loss still indicates a problem. | ☐ |
| V11 | Manual workflow checks pass | Owner login, mess creation, customer registration/approval, menu publish and meal response, bill generation and payment, Menu Insights rendering | ☐ |
| V12 | Normal scaling restored and redeploy is a clean no-op | History still holds exactly one row; Flyway reports "up to date. No migration necessary." | ☐ |
| V13 | *Optional:* schema-only export and/or Aiven snapshot taken | Not required. If taken, the export is present and shows `CREATE TABLE` for all 22 application tables. | ☐ |
| V14 | **The application started successfully, not just the Flyway check** | Log line `Started BackendApplication` and the service responding. The Flyway "up to date" line alone is not sufficient — a missing `FRONTEND_URL` fails startup afterwards. | ☐ |
| V15 | **The registration link points at the real deployed frontend** | Generate a customer registration link and confirm it starts with the deployed frontend origin from `FRONTEND_URL`, not `localhost:5173`. | ☐ |
| V16 | *Optional:* email delivery works | Not required. If `BREVO_API_KEY` is set, trigger a password reset and confirm the email is sent. Without a key, the send is refused with a logged `EmailConfigurationException` and the application is unaffected. | ☐ |

### Accepted risks — recorded, not blocking

| # | Item | Decision |
|---|------|----------|
| R1 | **Flyway 11.7.2 vs MySQL 8.4.11** — MySQL 8.4.11 is above Flyway 11.7.2's tested ceiling of MySQL 8.1, so a version warning is expected. Flyway 11.7.2 has not tested against MySQL 8.4.11, and it is **not** among Flyway's officially verified database versions. The warning path is non-fatal, and the baseline mechanism was verified end-to-end against a restored copy of the actual production schema. | Accepted. **Flyway 11.7.2 is retained for this deployment.** Expect the warning and do not treat it as a deployment failure; the success criteria are the baseline message, the startup message, and the history-row verification. **Any Flyway upgrade is deferred to a separate future change.** See [Known compatibility concern](#known-compatibility-concern-flyway-1172-and-mysql-8411). |
| R2 | **`MenuIntelligenceGeminiIT` fails** with `Google GenAI project-id must be set!` because `GEMINI_API_KEY` is unset. Proven pre-existing by reproducing the identical failure on code with no Flyway test change. | Accepted. The test is not part of the deployment gate and CI runs with `-DskipTests`. Not a regression. |
| R3 | **CI skips tests** — the workflow runs `mvn --batch-mode clean package -DskipTests`, so the Flyway change has no automated signal. | Accepted for this phase. Adding `mvn verify` is a separate follow-up. |
| R4 | **`ddl-auto=validate` is not used in production** — Hibernate performs no schema validation, so an unintended schema drift would not be caught at startup. | Accepted. `validate` is blocked by the MySQL `ENUM` type-mapping divergence; see [Known follow-up work](#known-follow-up-work). |
| R5 | **MySQL DDL is not transactional** — a failed migration leaves partial changes applied, and those changes are committed. | Accepted with the mitigation in the runbook's [partial DDL recovery procedure](#partial-ddl-recovery-procedure): inspect the schema, correct it manually or restore from a schema export or snapshot if one was taken, and only then realign the history metadata. `flyway repair` fixes Flyway's metadata only — it does not reverse partially executed DDL. Never `flyway clean`. |
| R6 | **Email delivery is unavailable without a valid `BREVO_API_KEY`** — the startup requirement was removed, so the application runs without it, but every send is refused. Password-reset and customer-approval emails are therefore not delivered, while the surrounding business operation still succeeds. | Accepted. The application is not in production use, and a missing key no longer prevents startup. Set a valid `BREVO_API_KEY` in Render when email is needed. See [Resolved issue: the Brevo startup requirement has been removed](#resolved-issue-the-brevo-startup-requirement-has-been-removed). |

### Current readiness verdict

> **NOT READY TO DEPLOY.**
>
> The implementation and the Flyway startup behaviour are verified, and the **production baseline already
> exists and is correct**: the live database holds exactly one successful version-0 `BASELINE` row, the 22
> application tables are intact, and no versioned migration has been applied. **The deployment is
> non-destructive** — it starts the application against an already-baselined database and changes no schema.
>
> The remaining gap is **operational, not technical**: **B6** (single-instance scaling) and **B7**
> (`FRONTEND_URL`) must be settled before the window opens, and **B3** (`SPRING_PROFILES_ACTIVE=prod`) and
> **B4** (the `CREATE`/`ALTER` grants) require a final recheck immediately before the window, because their
> values may have changed since they were last confirmed.
>
> **(B1) is resolved.** The `DROP TABLE` authorization is **no longer required**, because the destructive step
> was removed from the runbook once the existing baseline was confirmed. There is no destructive statement
> left in the active procedure.
>
> **(B2) is no longer a blocker.** The owner has confirmed that Smart Mess is not in production use, that
> existing application data may be lost, and that starting from a fresh database is acceptable. This
> deployment performs no schema change at all, so the exposure is lower still. A schema-only export and an
> Aiven snapshot remain available as recommended, optional precautions in runbook step 3.
>
> **(B5) is no longer a blocker.** The Brevo startup requirement has been removed. The application starts
> without a `BREVO_API_KEY`; email delivery simply stays unavailable until a valid key is configured.
>
> **(B7) is a mandatory check.** `FRONTEND_URL` has no default in the production profile, so it must be
> set to the real deployed frontend URL or the application will not start.
>
> The rollout must not be marked ready while **B6** or **B7** remain unresolved. B3 and B4 must be
> rechecked or confirmed on the day.

---

## Known follow-up work

These items are out of scope for this phase and are recorded so they are not lost.

### Known compatibility concern: Flyway 11.7.2 and MySQL 8.4.11

Flyway **11.7.2** is the version managed by the Spring Boot 3.5.16 dependency BOM. The production Aiven MySQL
server reports **Server version 8.4.11** in the schema export header.

**MySQL 8.4.11 is not among Flyway's officially verified database versions.** Redgate's published MySQL
driver reference lists the verified versions, and MySQL 8.4 is not among them; the supported-database matrix
omits 8.4 as well. That reference describes the current Flyway line rather than 11.7.2 specifically, so the
precise statement is: **Flyway 11.7.2 has not tested against MySQL 8.4.11, and MySQL 8.4.11 must not be
described as verified or certified by Flyway 11.7.2.**

This is a **"tested" versus "working"** distinction: 8.4.11 is above the version ceiling Flyway 11.7.2 has
actually exercised, not a configuration the product refuses to run.

**Why the warning appears.** Flyway 11.7.2's `MySQLDatabase.ensureSupported()` performs three checks against
the server version:

| Check | Behaviour | Result for MySQL 8.4.11 |
| --- | --- | --- |
| `ensureDatabaseIsRecentEnough("5.1")` | Throws `FlywayDbUpgradeRequiredException` — **hard failure** | Passes — 8.4.11 is at least 5.1 |
| `ensureDatabaseNotOlderThanOtherwise…("8.0", PREMIUM)` | Logs at INFO, and only when the server is older than 8.0 | Passes — the condition is never met |
| `recommendFlywayUpgradeIfNecessary("8.1")` | Calls `LOG.warn(...)` — **warning only** | Triggers — 8.4.11 is newer than 8.1 |

Only the third check fires, and its implementation is a `LOG.warn` with no exception. **The warning path is
non-fatal: it cannot prevent Flyway from starting, from validating the existing baseline, or from applying a
future migration.**

**The warning the operator should expect on MySQL 8.4.11:**

```
Flyway upgrade recommended: MySQL 8.4.11 is newer than this version of Flyway and support has not been tested.
The latest supported version of MySQL is 8.1.
```

The same warning text was observed during local verification against MySQL 9.0; the version in the message is
whatever the running server reports.

**What was actually verified against 8.4.11.** The startup behaviour this deployment depends on was validated
against a restored copy of the actual production schema (server version 8.4.11). The specific behaviours that
matter for this phase — reading an existing version-0 baseline, validating it, and reporting that no migration
is necessary against an unchanged schema — were all exercised successfully against the real 8.4.11 schema, with
zero SQL migrations applied and a byte-identical structural diff for all 22 application tables.

**Residual risk.** The behaviours that matter for this phase work, but they have not been exercised by Flyway's
own test matrix on 8.4.11. Specifically:

- The MySQL SQL parser is unchanged between Flyway 11.7.2 and 12.11.0, so `DELIMITER` handling, `#` comments
  and `ENUM` column definitions carry no additional parsing risk.
- `MySQLDatabaseType` accepts any server whose product name contains "MySQL", so there is no separate driver or
  server-version gate. The project's MySQL Connector/J 9.7.0 satisfies Flyway's stated minimum driver version.
- If Flyway 11.7.2 ever blocks or misbehaves against MySQL 8.4.11, the correct response is to upgrade Flyway
  to a version whose tested ceiling covers MySQL 8.4 — never to work around it by inserting history rows
  manually or by disabling `validate-on-migrate`.

**Decision: retain Flyway 11.7.2 for this deployment.** The warning is not cosmetic — it accurately reports
that this combination is outside Flyway's tested matrix — but it is non-fatal and the startup behaviour is
verified against the real schema. This deployment performs no destructive operation, so there is no fragile
moment during which an engine change would add risk. Flyway 12.x would raise the tested ceiling above
MySQL 8.4.11 and remove the warning, but it would also move the project off the version Spring Boot 3.5.16
tests with, add a second Jackson stack (Jackson 3, under the `tools.jackson` group) to a project that uses
Jackson 2 throughout, and introduce Flyway 12's new licensing model. **Any Flyway upgrade is deferred to a
separate future change**, to be scheduled once the baseline is live in production and at least one real
migration has run through it.

**Action for the operator.** Expect the warning in the deploy log during step 5 of the runbook. **Do not treat
the warning alone as a deployment failure.** The success criteria are the "up to date" message, the startup
message, and the history-row verification — see [Step 5](#step-5-deploy-the-flyway-enabled-application).

### Resolved issue: the Brevo startup requirement has been removed

The application previously refused to start without a Brevo API key:

```
Brevo API key is required.
```

This was thrown from the `EmailServiceImpl` constructor during bean creation, **after** Flyway had already
completed successfully. It was pre-existing and unrelated to Flyway, but it still left the service down after
a successful baseline, which made a healthy deploy look failed.

**That requirement has now been removed.** `EmailServiceImpl` no longer throws at construction when the key is
missing or blank. The key is validated immediately before each send instead, so:

- **The application starts** with or without a `BREVO_API_KEY`.
- **Email delivery remains unavailable** without a valid key. Each send raises an
  `EmailConfigurationException` with a clear message naming the missing setting.
- **Existing callers are unaffected.** All four email call sites already catch `RuntimeException` and log
  the failure, so the surrounding business operation still succeeds: a customer stays approved, a password
  reset request stays committed, and a queued email is recorded as failed rather than sent.

The production placeholder was changed to `${BREVO_API_KEY:}` so an unset variable resolves to an empty value
instead of failing to resolve.

**Verification.** Covered by `EmailServiceImplTest` (construction with a null, empty and blank key; every send
method failing clearly before any provider request; behaviour preserved when a key is configured) and by
`BackendApplicationWithoutBrevoTests`, which loads the full application context with no Brevo credential and
**without** mocking `EmailService` — so the real bean is proven to be constructible.

**Action for the operator.** Setting a valid `BREVO_API_KEY` in Render is still recommended so that email
actually works, but it is **no longer a deployment blocker**. It has been removed from the blockers table as
**B5** and is listed as an optional check in runbook step 1.

### Mandatory production configuration: `FRONTEND_URL`

`application-prod.properties` sets:

```properties
app.frontend.url=${FRONTEND_URL}
```

There is **no default**, so if `FRONTEND_URL` is not set in the Render environment the placeholder cannot be
resolved and the application **fails to start**. This is a mandatory value, unlike the Brevo key.

It must be the **real deployed frontend origin** — for example `https://<the deployed frontend host>`. It must
not be `http://localhost:5173`, which is the local-development default in `application.properties`, and it
must not be a placeholder.

**Why it matters.** The value is the base for every link the backend generates:

| Consumer | Link built from it |
|---|---|
| [`MessRegistrationServiceImpl`](../../backend/src/main/java/com/smartmess/backend/service/impl/MessRegistrationServiceImpl.java) | `/customer/register?registrationCode=…` — the customer registration link the owner shares |
| [`EmailServiceImpl`](../../backend/src/main/java/com/smartmess/backend/service/impl/EmailServiceImpl.java) | `/reset-password?token=…` — the password reset link |
| [`EmailServiceImpl`](../../backend/src/main/java/com/smartmess/backend/service/impl/EmailServiceImpl.java) | `/customer/login` and `/customer/my-bills` or `/customer/mess-details` — the links inside approval and notification emails |

A wrong or placeholder value produces links that point somewhere useless, so the application appears to work
while registration and password reset are broken for real users.

**Action for the operator.** Confirm `FRONTEND_URL` is set to the real deployed frontend URL in the Render
environment before the maintenance window. This is tracked as **B7** in the blockers table and as a mandatory
check in runbook step 1. It is unrelated to Flyway, and a failure here occurs *after* a successful baseline,
so do not misdiagnose it as a Flyway failure.

### Unrelated issue: `MenuIntelligenceGeminiIT` requires a Google GenAI credential

The `MenuIntelligenceGeminiIT` integration test fails with:

```
java.lang.IllegalArgumentException: Google GenAI project-id must be set!
```

because `GEMINI_API_KEY` is not set in the test environment. This is:

- **Pre-existing.** Proven by reproducing the identical failure at commit `75f0fec` in an isolated
  `git worktree`, i.e. on code with no Flyway test-configuration change.
- **Unrelated to Flyway.** The test already sets `spring.flyway.enabled=false`; the failure occurs in the
  Gemini client construction, before any database interaction.
- **Not fixed in this phase.** Supplying a real Gemini credential in the test environment is a separate
  concern, and the test is not part of the deployment gate.

**Action.** The test remains excluded from the deployment-readiness gate. It must not be treated as a
regression when the branch is deployed. CI currently runs `mvn --batch-mode clean package -DskipTests`, so
this failure does not block the build.

### Deferred: upgrade Flyway off the Spring Boot 3.5.16 BOM version

Flyway **11.7.2** is retained for this deployment by decision, because the MySQL 8.4.11 compatibility warning
is non-fatal and the startup behaviour was verified against the real production schema. The upgrade is
therefore a **separate future change**, not something to bundle into this deployment.

**When to do it.** Once the baseline is live in production **and** at least one real SQL migration has run
through it. Upgrading the migration engine in the same release that first applies real migrations would
combine two variables at the most fragile moment of the rollout.

**What it would involve.** Spring Boot exposes `flyway.version` as a supported override property, so the
change would be a property override plus a verification cycle. The target should preferably be a version
Spring Boot itself manages, rather than a manual override to a newer line.

**What to weigh before doing it.**

- Flyway 12.x raises the tested MySQL ceiling above 8.4.11, which removes the warning entirely.
- Flyway 12.x adds a **Jackson 3** dependency (`tools.jackson.core:jackson-databind`) alongside the project's
  existing Jackson 2 stack (`com.fasterxml.jackson`, 2.21.4). The two coexist under different group IDs, so
  they do not conflict, but a second Jackson stack is added.
- Flyway 12.x introduces a new licensing model with a `flyway.communityDBSupportEnabled` flag. **MySQL is
  unaffected** — it is not a community database type — but the flag must be understood before upgrading.
- Spring Boot 3.5.16's Flyway autoconfiguration was written to tolerate Flyway 12 (it catches the
  `NoSuchMethodError` for the removed `cleanOnValidationError` method), so the combination is supported. It is
  nevertheless not the combination Spring Boot tests with.
- The baseline mechanism itself is unchanged between 11.7.2 and 12.x, including the `!schemaHistory.exists()`
  guard, so the startup behaviour against an existing baseline would be identical.

**Verification required.** Re-run the disposable-database baseline verification against a restored copy of the
production schema with the new version, and confirm the baseline row, the zero-SQL-migration count and the
22-table structural diff are unchanged.

### 1. Move production to `ddl-auto=validate`

`validate` fails today because the production `ENUM` columns on `menu_intelligence_analysis_runs` are mapped
by Hibernate as `varchar(20)`. A follow-up change must resolve that divergence first, either by:

- mapping the entity columns explicitly to the native `ENUM` type, or
- converting the production columns to `VARCHAR` through a Flyway migration.

Only then should `spring.jpa.hibernate.ddl-auto` move from `none` to `validate`.

### 2. Add automated test coverage in CI

CI currently runs `mvn --batch-mode clean package -DskipTests`, so no test executes on pull requests or
pushes. Adding `mvn verify` to the workflow would give the Flyway rollout an automated signal. This is
independent work and is not part of this phase.

### 3. Add a dedicated Flyway integration test

A test that applies migrations to a dedicated scratch database and asserts the expected version and an
idempotent second run would catch migration defects before they reach production. It must use its own
database and must not reuse `smart_mess` or `smart_mess_worker_test`.

---

## Future migrations

The first Flyway migration is reserved for the AppSumo licensing work and will be introduced separately,
after this rollout is verified in production.

**Illustrative future filename:**

```
backend/src/main/resources/db/migration/V1__create_appsumo_licensing_tables.sql
```

That migration is expected to create the licensing table with `UNIQUE` constraints on the license key, the
owner and the mess, which is what mechanically enforces the one license to one mess to one owner
relationship. Those constraints cannot be reliably added to an existing table by `ddl-auto=update`, which is
one of the main reasons for adopting Flyway.

Because the baseline is version `0`, `V1` will execute normally. If `spring.flyway.baseline-version` were
left at the Spring Boot default of `1`, this migration would be marked `BASELINE_IGNORED` and silently never
run.

---

## Execution rules

- Work through one stage at a time, using a separate prompt per stage.
- Inspect the relevant files before modifying them.
- Avoid unrelated refactoring and unnecessary security changes.
- Do not connect to or modify the production Aiven database.
- Do not commit, push, merge or deploy without explicit approval.
- Report completed work and verification results after each stage.
- If an unexpected technical issue arises, stop and report it instead of expanding the scope.
