package com.smartmess.backend.migration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.smartmess.backend.service.EmailService;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;

/**
 * Verifies that the AppSumo licensing migration applies cleanly to a
 * real MySQL schema and that the resulting schema matches the JPA
 * entity mappings.
 *
 * <p>The test owns a dedicated scratch database. It never touches
 * smart_mess, smart_mess_worker_test or any production database.
 *
 * <p>The scenario mirrors production exactly. The pre-existing
 * application schema is created first, it is baselined at version 0,
 * and the V1 migration is then applied on top of it. This proves that
 * V1 resolves as PENDING against a version 0 baseline and is never
 * skipped as BASELINE_IGNORED.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/smart_mess_appsumo_migration_test",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.jpa.show-sql=false",
        "spring.flyway.enabled=false",
        "app.seed-demo-data=false",
        "app.billing.automation.enabled=false",
        "app.mail.notifications.enabled=false",
        "app.cashfree.enabled=false",
        "app.appsumo.enabled=false"
})
@ContextConfiguration(initializers =
        AppSumoLicensingMigrationTest.TestDatabaseGuard.class)
class AppSumoLicensingMigrationTest {

    private static final String TEST_DATABASE =
            "smart_mess_appsumo_migration_test";

    private static final String TEST_DATABASE_URL =
            "jdbc:mysql://localhost:3306/" + TEST_DATABASE;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private EmailService emailService;

    /**
     * The minimal pre-existing application schema that the licensing
     * migration depends on.
     *
     * <p>Only the tables referenced by the foreign keys are needed.
     */
    private static final String LEGACY_SCHEMA_SQL = """
            CREATE TABLE IF NOT EXISTS messes (
                mess_id BIGINT NOT NULL AUTO_INCREMENT,
                mess_name VARCHAR(100) NOT NULL,
                registration_code VARCHAR(36) NOT NULL,
                created_at DATETIME NOT NULL,
                updated_at DATETIME NOT NULL,
                PRIMARY KEY (mess_id),
                UNIQUE KEY uk_messes_registration_code (registration_code)
            ) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4
              COLLATE = utf8mb4_unicode_ci;

            CREATE TABLE IF NOT EXISTS mess_owners (
                mess_owner_id BIGINT NOT NULL AUTO_INCREMENT,
                full_name VARCHAR(100) NOT NULL,
                mess_id BIGINT NOT NULL,
                mobile_number VARCHAR(10) NOT NULL,
                email VARCHAR(100) NOT NULL,
                password VARCHAR(255) NOT NULL,
                status VARCHAR(20) NOT NULL,
                created_at DATETIME NOT NULL,
                updated_at DATETIME NOT NULL,
                PRIMARY KEY (mess_owner_id),
                UNIQUE KEY uk_mess_owners_mess (mess_id),
                CONSTRAINT fk_mess_owners_mess
                    FOREIGN KEY (mess_id) REFERENCES messes (mess_id)
            ) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4
              COLLATE = utf8mb4_unicode_ci;
            """;

    @BeforeEach
    void prepareSchema() {

        /*
         * Drop the licensing tables so every test starts from the
         * same pre-migration state.
         *
         * The event ledger references both the key records and the
         * unmatched key records, so it is dropped first. The foreign
         * key checks are disabled because the licensing tables
         * reference each other.
         */
        jdbc.execute("SET FOREIGN_KEY_CHECKS=0");

        jdbc.execute("DROP TABLE IF EXISTS appsumo_oauth_states");
        jdbc.execute("DROP TABLE IF EXISTS appsumo_license_events");
        jdbc.execute("DROP TABLE IF EXISTS appsumo_license_keys");
        jdbc.execute("DROP TABLE IF EXISTS appsumo_unmatched_license_keys");
        jdbc.execute("DROP TABLE IF EXISTS mess_licenses");
        jdbc.execute("DROP TABLE IF EXISTS flyway_schema_history");

        jdbc.execute("SET FOREIGN_KEY_CHECKS=1");

        /*
         * Baseline the pre-existing schema at version 0, exactly as
         * production is baselined, then apply the V1 migration.
         */
        Flyway flyway = Flyway.configure()
                .dataSource(
                        TEST_DATABASE_URL,
                        "root",
                        System.getenv("LOCAL_DB_PASSWORD")
                )
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .baselineDescription("Existing production schema")
                .cleanDisabled(false)
                .load();

        MigrateResult result = flyway.migrate();

        assertEquals(
                4,
                result.migrationsExecuted,
                "Exactly the V1, V2, V3 and V4 migrations must be "
                        + "applied on top of the version 0 baseline."
        );
    }

    /**
     * Refuses to run against any database other than the dedicated
     * scratch database, and prepares the pre-existing application
     * schema before the Spring context starts.
     *
     * <p>The schema must exist before the context starts, because
     * Hibernate validates the entity mappings at startup and the
     * application runs a data loader that queries the mess table.
     */
    public static class TestDatabaseGuard
            implements ApplicationContextInitializer<ConfigurableApplicationContext> {

        @Override
        public void initialize(
                ConfigurableApplicationContext context) {

            String url = context.getEnvironment()
                    .getProperty(
                            "spring.datasource.url",
                            ""
                    );

            if (!TEST_DATABASE_URL.equals(url)) {
                throw new IllegalStateException(
                        "The migration test requires the exact "
                                + TEST_DATABASE + " database."
                );
            }

            prepareLegacySchema();
        }
    }

    /**
     * Creates the minimal pre-existing application schema that the
     * licensing migration depends on.
     *
     * <p>Only the tables referenced by the foreign keys are needed.
     */
    private static void prepareLegacySchema() {

        try (java.sql.Connection connection =
                     java.sql.DriverManager.getConnection(
                             TEST_DATABASE_URL,
                             "root",
                             System.getenv("LOCAL_DB_PASSWORD")
                     )) {

            for (String statement :
                    LEGACY_SCHEMA_SQL.split(";")) {

                if (!statement.isBlank()) {
                    connection.createStatement()
                            .execute(statement);
                }
            }

        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException(
                    "The migration test could not prepare the scratch "
                            + "schema.",
                    exception
            );
        }
    }

    @Test
    void migrationAppliesAndCreatesTheLicensingTables() {

        /*
         * The application context already ran Flyway at startup.
         * Assert that the migration is recorded as applied.
         */
        List<String> applied = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history "
                        + "WHERE type = 'SQL' AND version = '1' "
                        + "AND success = 1",
                String.class
        );

        assertFalse(
                applied.isEmpty(),
                "The V1 migration must be recorded as applied."
        );

        for (String table : List.of(
                "mess_licenses",
                "appsumo_license_keys",
                "appsumo_license_events",
                "appsumo_oauth_states")) {

            assertTrue(
                    tableExists(table),
                    "The table " + table + " must exist."
            );
        }
    }

    @Test
    void licensingTablesDoNotStorePlaintextLicenseKeys() {

        /*
         * No column in the licensing schema may hold a plaintext
         * license key. The key is stored only as a ciphertext and as a
         * keyed lookup hash.
         */
        assertFalse(
                hasColumn("appsumo_license_keys", "license_key"),
                "appsumo_license_keys must not have a plaintext key column."
        );

        assertFalse(
                hasColumn("appsumo_license_events", "license_key"),
                "appsumo_license_events must not hold a license key."
        );

        assertFalse(
                hasColumn("appsumo_license_events", "raw_payload"),
                "appsumo_license_events must not hold a raw payload."
        );

        assertFalse(
                hasColumn("appsumo_license_events", "signature"),
                "appsumo_license_events must not hold a signature."
        );

        assertFalse(
                hasColumn("appsumo_oauth_states", "state"),
                "appsumo_oauth_states must not hold the raw state value."
        );

        assertTrue(
                hasColumn("appsumo_license_keys", "key_ciphertext")
        );

        assertTrue(
                hasColumn("appsumo_license_keys", "key_lookup_hash")
        );
    }

    @Test
    void messLicensesEnforcesOneLicencePerMess() {

        assertTrue(
                hasUniqueIndex("mess_licenses", "mess_id"),
                "mess_licenses must enforce one licence per mess."
        );
    }

    @Test
    void appSumoLicenseKeysEnforcesAUniqueLookupHash() {

        assertTrue(
                hasUniqueIndex(
                        "appsumo_license_keys",
                        "key_lookup_hash"
                ),
                "The lookup hash must be unique."
        );
    }

    @Test
    void appSumoLicenseEventsEnforcesTheIdempotencyConstraint() {

        assertTrue(
                hasUniqueIndex(
                        "appsumo_license_events",
                        "license_key_record_id,event_type,event_created_at"
                ),
                "The event ledger must enforce its idempotency constraint."
        );
    }

    @Test
    void foreignKeysReferenceTheLicensingTables() {

        assertTrue(
                hasForeignKey(
                        "mess_licenses",
                        "mess_id",
                        "messes"
                ),
                "mess_licenses must reference messes."
        );

        assertTrue(
                hasForeignKey(
                        "appsumo_license_keys",
                        "mess_license_id",
                        "mess_licenses"
                ),
                "appsumo_license_keys must reference mess_licenses."
        );

        assertTrue(
                hasForeignKey(
                        "appsumo_license_keys",
                        "prev_license_key_id",
                        "appsumo_license_keys"
                ),
                "appsumo_license_keys must reference its previous key."
        );

        assertTrue(
                hasForeignKey(
                        "appsumo_license_events",
                        "license_key_record_id",
                        "appsumo_license_keys"
                ),
                "appsumo_license_events must reference the key records."
        );

        assertTrue(
                hasForeignKey(
                        "appsumo_oauth_states",
                        "mess_id",
                        "messes"
                ),
                "appsumo_oauth_states must reference messes."
        );
    }

    @Test
    void previousKeyLinkIsNullableSoAFirstKeyHasNoPredecessor() {

        String nullable = jdbc.queryForObject(
                "SELECT IS_NULLABLE FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                        + "AND COLUMN_NAME = ?",
                String.class,
                TEST_DATABASE,
                "appsumo_license_keys",
                "prev_license_key_id"
        );

        assertEquals("YES", nullable);
    }

    @Test
    void eventOrderingWatermarkIsNullableForANewKey() {

        /*
         * A null watermark means no event has been applied for this
         * key yet, so every event must be evaluated.
         */
        for (String column : List.of(
                "last_event_created_at",
                "last_event_rank")) {

            String nullable = jdbc.queryForObject(
                    "SELECT IS_NULLABLE FROM information_schema.COLUMNS "
                            + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                            + "AND COLUMN_NAME = ?",
                    String.class,
                    TEST_DATABASE,
                    "appsumo_license_keys",
                    column
            );

            assertEquals("YES", nullable);
        }
    }

    @Test
    void migrationIsIdempotentOnASecondRun() {

        Flyway flyway = Flyway.configure()
                .dataSource(
                        TEST_DATABASE_URL,
                        "root",
                        System.getenv("LOCAL_DB_PASSWORD")
                )
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .cleanDisabled(false)
                .load();

        MigrateResult result = flyway.migrate();

        assertEquals(
                0,
                result.migrationsExecuted,
                "A second migrate must apply nothing."
        );

        assertTrue(
                tableExists("mess_licenses"),
                "The schema must survive a second migrate."
        );
    }

    @Test
    void theVersionZeroBaselineIsRecordedAndV1IsNotSkipped() {

        /*
         * The production schema is baselined at version 0. V1 must
         * resolve as PENDING and execute. If the baseline version were
         * left at the Spring Boot default of 1, V1 would be marked
         * BASELINE_IGNORED and silently never run.
         */
        List<String> baseline = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history "
                        + "WHERE type = 'BASELINE' AND success = 1",
                String.class
        );

        assertFalse(
                baseline.isEmpty(),
                "The version 0 baseline must be recorded."
        );

        assertEquals("0", baseline.get(0));

        List<String> ignored = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history "
                        + "WHERE type = 'BASELINE_IGNORED'",
                String.class
        );

        assertTrue(
                ignored.isEmpty(),
                "V1 must never be marked BASELINE_IGNORED."
        );
    }

    @Test
    void auditTimestampsUseTheSamePrecisionAsTheExistingProductionSchema() {

        /*
         * Every table created by Hibernate in this project stores its
         * timestamps as datetime(6). The licensing tables must use the
         * same precision, otherwise the local schema created by
         * Hibernate and the production schema created by Flyway would
         * diverge.
         */
        for (String table : List.of(
                "mess_licenses",
                "appsumo_license_keys",
                "appsumo_license_events",
                "appsumo_oauth_states")) {

            for (String column : List.of(
                    "created_at",
                    "updated_at")) {

                String type = jdbc.queryForObject(
                        "SELECT COLUMN_TYPE FROM information_schema.COLUMNS "
                                + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                                + "AND COLUMN_NAME = ?",
                        String.class,
                        TEST_DATABASE,
                        table,
                        column
                );

                assertEquals(
                        "datetime(6)",
                        type,
                        table + "." + column + " must use datetime(6)."
                );
            }
        }
    }

    @Test
    void enumColumnsUseNativeMySqlEnumsLikeEveryOtherEnumInThisSchema() {

        /*
         * The project maps every enum column as a native MySQL ENUM.
         * The licensing tables must follow the same convention.
         */
        assertEnumColumn("mess_licenses", "provider");
        assertEnumColumn("mess_licenses", "license_status");
        assertEnumColumn("appsumo_license_keys", "key_status");
        assertEnumColumn("appsumo_license_events", "event_type");
        assertEnumColumn("appsumo_license_events", "processing_status");
    }

    @Test
    void theCiphertextColumnIsWideEnoughForAnEncryptedKey() {

        /*
         * The entity declares VARBINARY(512) so the local schema
         * matches the production schema. The column must be able to
         * hold a ciphertext of an AppSumo license key.
         */
        String type = jdbc.queryForObject(
                "SELECT COLUMN_TYPE FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                        + "AND COLUMN_NAME = ?",
                String.class,
                TEST_DATABASE,
                "appsumo_license_keys",
                "key_ciphertext"
        );

        assertEquals("varbinary(512)", type);
    }

    @Test
    void theV4MigrationAddsTheOAuthStagingColumns() {

        assertTrue(
                columnExists(
                        "appsumo_oauth_states",
                        "flow_status",
                        "varchar(20)"),
                "The flow outcome column must exist."
        );

        assertTrue(
                columnExists(
                        "appsumo_oauth_states",
                        "license_key_ciphertext",
                        "varbinary(512)"),
                "The staged ciphertext column must exist and be wide "
                        + "enough for an encrypted key."
        );

        assertTrue(
                columnExists(
                        "appsumo_oauth_states",
                        "staged_license_status",
                        "varchar(20)"),
                "The staged status column must exist."
        );

        assertTrue(
                columnExists(
                        "appsumo_oauth_states",
                        "staged_license_tier",
                        "int"),
                "The staged tier column must exist."
        );

        assertTrue(
                columnExists(
                        "appsumo_oauth_states",
                        "staged_at",
                        "datetime(6)"),
                "The staged timestamp column must exist."
        );
    }

    @Test
    void theFlowStatusColumnDefaultsToPending() {

        String defaultValue = jdbc.queryForObject(
                "SELECT COLUMN_DEFAULT FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                        + "AND COLUMN_NAME = ?",
                String.class,
                TEST_DATABASE,
                "appsumo_oauth_states",
                "flow_status"
        );

        assertEquals(
                "PENDING",
                defaultValue,
                "A flow must start as PENDING without a backfill."
        );
    }

    @Test
    void theStagedLookupHashIsNotUnique() {

        /*
         * The staged lookup hash is cleared when a flow reaches a
         * terminal state, so its occupancy is bounded by the number of
         * in-flight flows. A unique index here would turn a stale row
         * into a permanent lockout for that licence.
         *
         * The uniqueness of a linked licence is enforced by
         * uk_appsumo_license_keys_lookup_hash instead.
         */
        Integer uniqueCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.STATISTICS "
                        + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                        + "AND COLUMN_NAME = ? AND NON_UNIQUE = 0",
                Integer.class,
                TEST_DATABASE,
                "appsumo_oauth_states",
                "license_key_lookup_hash"
        );

        assertEquals(
                0,
                uniqueCount,
                "The staged lookup hash must not carry a unique index."
        );
    }

    @Test
    void theV4MigrationAddsNoTableAndModifiesNoExistingColumn() {

        /*
         * V4 only extends appsumo_oauth_states. The earlier
         * migrations must be untouched, so their tables keep exactly
         * the columns they had.
         */
        assertFalse(
                tableExists("appsumo_staged_licenses"),
                "The staged licence must live on the flow row, so no "
                        + "second table is created."
        );

        assertTrue(
                columnExists(
                        "appsumo_license_keys",
                        "key_ciphertext",
                        "varbinary(512)"),
                "V1 columns must be untouched by V4."
        );

        assertTrue(
                columnExists(
                        "appsumo_license_events",
                        "payload_fingerprint",
                        "varchar(64)"),
                "V2 columns must be untouched by V4."
        );

        assertTrue(
                columnExists(
                        "appsumo_license_events",
                        "unmatched_license_key_record_id",
                        "bigint"),
                "V3 columns must be untouched by V4."
        );
    }

    private boolean columnExists(
            String table,
            String column,
            String type) {

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                        + "AND COLUMN_NAME = ? AND COLUMN_TYPE = ?",
                Integer.class,
                TEST_DATABASE,
                table,
                column,
                type
        );

        return count != null && count > 0;
    }

    private void assertEnumColumn(String table, String column) {

        String type = jdbc.queryForObject(
                "SELECT COLUMN_TYPE FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                        + "AND COLUMN_NAME = ?",
                String.class,
                TEST_DATABASE,
                table,
                column
        );

        assertTrue(
                type.startsWith("enum("),
                table + "." + column + " must be a native MySQL enum, "
                        + "but was " + type + "."
        );
    }

    @Test
    void theEventLedgerCarriesThePayloadFingerprintColumn() {

        /*
         * The fingerprint column carries the SHA-256 digest of the
         * exact raw body. It is a digest, never the payload.
         */
        assertTrue(
                hasColumn("appsumo_license_events", "payload_fingerprint"),
                "The event ledger must carry the payload fingerprint."
        );
    }

    @Test
    void thePayloadFingerprintIsUnique() {

        /*
         * The unique constraint over the fingerprint is the
         * idempotency mechanism. It works for an event that is not
         * yet linked to a key record, which the key scoped
         * constraint cannot do, because MySQL permits any number of
         * NULL values in a unique index.
         */
        assertTrue(
                hasUniqueIndex(
                        "appsumo_license_events",
                        "payload_fingerprint"
                ),
                "The payload fingerprint must be unique."
        );
    }

    @Test
    void thePayloadFingerprintColumnMatchesTheEntityMapping() {

        /*
         * Hibernate maps a String column to varchar, so the
         * migration must use varchar as well. A char column would
         * make the local schema and the production schema differ.
         */
        String type = jdbc.queryForObject(
                "SELECT COLUMN_TYPE FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                        + "AND COLUMN_NAME = ?",
                String.class,
                TEST_DATABASE,
                "appsumo_license_events",
                "payload_fingerprint"
        );

        assertEquals("varchar(64)", type);
    }

    @Test
    void thePreviousKeyLinkIsNotUnique() {

        /*
         * A key can be the predecessor of more than one replacement
         * over its lifetime, so the link must not be unique.
         */
        Integer uniqueCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.STATISTICS "
                        + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                        + "AND COLUMN_NAME = ? AND NON_UNIQUE = 0",
                Integer.class,
                TEST_DATABASE,
                "appsumo_license_keys",
                "prev_license_key_id"
        );

        assertEquals(
                0,
                uniqueCount,
                "The previous key link must not be unique."
        );
    }

    @Test
    void booleanColumnsUseTheSameStorageTypeAsTheExistingSchema() {

        /*
         * Every boolean column in this schema is a bit column, so
         * the licensing tables must use the same storage type. The
         * MySQL BOOLEAN alias resolves to tinyint(1), which would
         * make this table the only one with a different boolean
         * type.
         */
        String type = jdbc.queryForObject(
                "SELECT COLUMN_TYPE FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                        + "AND COLUMN_NAME = ?",
                String.class,
                TEST_DATABASE,
                "appsumo_license_events",
                "is_test_event"
        );

        assertEquals("bit(1)", type);
    }

    @Test
    void theUnmatchedLicenseKeyTableExistsAndHoldsNoPlaintextKey() {

        assertTrue(
                tableExists("appsumo_unmatched_license_keys"),
                "The unmatched license key table must exist."
        );

        assertTrue(
                hasColumn(
                        "appsumo_unmatched_license_keys",
                        "key_lookup_hash"
                ),
                "The unmatched key must be held by its lookup hash."
        );

        assertFalse(
                hasColumn(
                        "appsumo_unmatched_license_keys",
                        "license_key"
                ),
                "The unmatched key table must not hold a plaintext key."
        );

        assertTrue(
                hasUniqueIndex(
                        "appsumo_unmatched_license_keys",
                        "key_lookup_hash"
                ),
                "The unmatched lookup hash must be unique."
        );
    }

    @Test
    void theEventLedgerLinksToTheUnmatchedKeyRecords() {

        assertTrue(
                hasColumn(
                        "appsumo_license_events",
                        "unmatched_license_key_record_id"
                ),
                "The event ledger must link to unmatched key records."
        );

        assertTrue(
                hasForeignKey(
                        "appsumo_license_events",
                        "unmatched_license_key_record_id",
                        "appsumo_unmatched_license_keys"
                ),
                "The unmatched key link must be a foreign key."
        );
    }

    @Test
    void theUnmatchedKeyWatermarkColumnsAreNullable() {

        /*
         * A null watermark means no event has been recorded for the
         * unmatched key yet, so every event must be evaluated.
         */
        for (String column : List.of(
                "last_event_created_at",
                "last_event_rank")) {

            String nullable = jdbc.queryForObject(
                    "SELECT IS_NULLABLE FROM information_schema.COLUMNS "
                            + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                            + "AND COLUMN_NAME = ?",
                    String.class,
                    TEST_DATABASE,
                    "appsumo_unmatched_license_keys",
                    column
            );

            assertEquals("YES", nullable);
        }
    }

    @Test
    void allThreeMigrationsAreRecordedAsApplied() {

        List<String> applied = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history "
                        + "WHERE type = 'SQL' AND success = 1 "
                        + "ORDER BY version",
                String.class
        );

        assertTrue(applied.contains("1"), "V1 must be applied.");
        assertTrue(applied.contains("2"), "V2 must be applied.");
        assertTrue(applied.contains("3"), "V3 must be applied.");
    }

    private boolean tableExists(String table) {

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.TABLES "
                        + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?",
                Integer.class,
                TEST_DATABASE,
                table
        );

        return count != null && count > 0;
    }

    private boolean hasColumn(String table, String column) {

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                        + "AND COLUMN_NAME = ?",
                Integer.class,
                TEST_DATABASE,
                table,
                column
        );

        return count != null && count > 0;
    }

    private boolean hasUniqueIndex(
            String table,
            String columns) {

        /*
         * A unique index over an exact column set is reported by
         * information_schema as NON_UNIQUE = 0 for every column of
         * that index. The index columns are read in order and
         * compared against the expected column set.
         */
        List<String> indexNames = jdbc.queryForList(
                "SELECT DISTINCT INDEX_NAME "
                        + "FROM information_schema.STATISTICS "
                        + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                        + "AND NON_UNIQUE = 0",
                String.class,
                TEST_DATABASE,
                table
        );

        for (String indexName : indexNames) {

            List<String> indexColumns = jdbc.queryForList(
                    "SELECT COLUMN_NAME "
                            + "FROM information_schema.STATISTICS "
                            + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                            + "AND INDEX_NAME = ? "
                            + "ORDER BY SEQ_IN_INDEX",
                    String.class,
                    TEST_DATABASE,
                    table,
                    indexName
            );

            if (String.join(",", indexColumns).equals(columns)) {
                return true;
            }
        }

        return false;
    }

    private boolean hasForeignKey(
            String table,
            String column,
            String referencedTable) {

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.KEY_COLUMN_USAGE "
                        + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                        + "AND COLUMN_NAME = ? "
                        + "AND REFERENCED_TABLE_NAME = ?",
                Integer.class,
                TEST_DATABASE,
                table,
                column,
                referencedTable
        );

        return count != null && count > 0;
    }
}
