package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.smartmess.backend.entity.AppSumoLicenseEvent;
import com.smartmess.backend.entity.AppSumoLicenseKey;
import com.smartmess.backend.entity.AppSumoUnmatchedLicenseKey;
import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.enums.LicenseEventProcessingStatus;
import com.smartmess.backend.enums.LicenseEventType;
import com.smartmess.backend.enums.LicenseKeyStatus;
import com.smartmess.backend.enums.LicenseStatus;
import com.smartmess.backend.exception.AppSumoAuthenticationException;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.repository.AppSumoLicenseEventRepository;
import com.smartmess.backend.repository.AppSumoLicenseKeyRepository;
import com.smartmess.backend.repository.AppSumoUnmatchedLicenseKeyRepository;
import com.smartmess.backend.repository.MessLicenseRepository;
import com.smartmess.backend.service.AppSumoLicenseKeyCipher;
import com.smartmess.backend.service.AppSumoWebhookService;
import com.smartmess.backend.service.AppSumoWebhookService.WebhookOutcome;

import jakarta.persistence.EntityManager;

/**
 * Integration coverage for the AppSumo webhook processing path
 * against a real MySQL database.
 *
 * <p>These cases depend on real database behaviour and cannot be
 * proven with mocks: concurrent duplicate delivery, transaction
 * rollback, pessimistic locking and the unique constraint that
 * enforces idempotency.
 *
 * <p>The test owns a dedicated scratch database and never touches
 * smart_mess, smart_mess_worker_test or any production database.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/smart_mess_appsumo_webhook_test",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.flyway.enabled=false",
        "app.seed-demo-data=false",
        "app.billing.automation.enabled=false",
        "app.mail.notifications.enabled=false",
        "app.cashfree.enabled=false",
        "app.appsumo.enabled=true",
        "app.appsumo.private-key=integration-test-private-key",
        "app.appsumo.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.appsumo.lookup-hash-key=ZmVkY2JhOTg3NjU0MzIxMGZlZGNiYTk4NzY1NDMyMTA=",
        "app.mail.brevo.api-key=unused-in-integration-tests"
})
@ContextConfiguration(initializers =
        AppSumoWebhookDatabaseIntegrationTest.TestDatabaseGuard.class)
class AppSumoWebhookDatabaseIntegrationTest {

    private static final String TEST_DATABASE =
            "smart_mess_appsumo_webhook_test";

    private static final String TEST_DATABASE_URL =
            "jdbc:mysql://localhost:3306/" + TEST_DATABASE;

    private static final String PRIVATE_KEY =
            "integration-test-private-key";

    private static final Instant NOW =
            Instant.parse("2026-12-12T10:00:00Z");

    @Autowired
    private AppSumoWebhookService webhookService;

    @Autowired
    private AppSumoLicenseEventRepository eventRepository;

    @Autowired
    private AppSumoLicenseKeyRepository keyRepository;

    @Autowired
    private AppSumoUnmatchedLicenseKeyRepository unmatchedKeyRepository;

    @Autowired
    private MessLicenseRepository licenseRepository;

    @Autowired
    private AppSumoLicenseKeyCipher cipher;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private com.smartmess.backend.service.EmailService emailService;

    /**
     * Refuses to run against any database other than the dedicated
     * scratch database.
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
                        "The webhook integration test requires the "
                                + "exact " + TEST_DATABASE
                                + " database."
                );
            }
        }
    }

    @TestConfiguration
    static class FixedClockConfiguration {

        @Bean
        @Primary
        Clock webhookIntegrationClock() {
            return Clock.fixed(
                    NOW,
                    ZoneId.of("Asia/Kolkata")
            );
        }
    }

    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);

        /*
         * The key table references itself through prev_license_key_id,
         * so the link is cleared before the rows are removed.
         */
        jdbc.execute(
                "SET FOREIGN_KEY_CHECKS=0"
        );

        jdbc.execute(
                "DELETE FROM appsumo_license_events"
        );

        jdbc.execute(
                "DELETE FROM appsumo_unmatched_license_keys"
        );

        jdbc.execute(
                "DELETE FROM appsumo_license_keys"
        );

        jdbc.execute(
                "DELETE FROM mess_licenses"
        );

        jdbc.execute(
                "DELETE FROM messes"
        );

        jdbc.execute(
                "SET FOREIGN_KEY_CHECKS=1"
        );

        entityManager.clear();
    }

    @Test
    void anInvalidSignatureWritesNothingToTheDatabase() {

        byte[] body = purchaseBody(
                "key-one",
                "purchase",
                1000L
        ).getBytes(StandardCharsets.UTF_8);

        assertThrows(
                AppSumoAuthenticationException.class,
                () -> webhookService.handleWebhook(
                        body,
                        timestamp(),
                        "0".repeat(64)
                )
        );

        assertEquals(
                0,
                eventRepository.count(),
                "An invalid signature must not write any event."
        );

        assertEquals(
                0,
                keyRepository.count(),
                "An invalid signature must not write any key."
        );

        assertEquals(
                0,
                licenseRepository.count(),
                "An invalid signature must not write any licence."
        );
    }

    @Test
    void malformedJsonIsRejectedAndWritesNothing() {

        byte[] body = "{not-json".getBytes(StandardCharsets.UTF_8);

        assertThrows(
                BusinessException.class,
                () -> webhookService.handleWebhook(
                        body,
                        timestamp(),
                        sign(timestamp(), body)
                )
        );

        assertEquals(0, eventRepository.count());
    }

    @Test
    void aMissingLicenseKeyIsRejected() {

        byte[] body = "{\"event\":\"purchase\",\"created_at\":1000}"
                .getBytes(StandardCharsets.UTF_8);

        assertThrows(
                BusinessException.class,
                () -> webhookService.handleWebhook(
                        body,
                        timestamp(),
                        sign(timestamp(), body)
                )
        );

        assertEquals(0, eventRepository.count());
    }

    @Test
    void aMissingCreatedAtIsRejected() {

        byte[] body = "{\"event\":\"purchase\",\"license_key\":\"k\"}"
                .getBytes(StandardCharsets.UTF_8);

        assertThrows(
                BusinessException.class,
                () -> webhookService.handleWebhook(
                        body,
                        timestamp(),
                        sign(timestamp(), body)
                )
        );

        assertEquals(0, eventRepository.count());
    }

    @Test
    void anUnsupportedEventTypeIsRejected() {

        byte[] body = purchaseBody(
                "key-one",
                "not_a_real_event",
                1000L
        ).getBytes(StandardCharsets.UTF_8);

        assertThrows(
                BusinessException.class,
                () -> webhookService.handleWebhook(
                        body,
                        timestamp(),
                        sign(timestamp(), body)
                )
        );

        assertEquals(0, eventRepository.count());
    }

    @Test
    void aPurchaseEventIsRecordedButLinksNoLicenceYet() {

        WebhookOutcome outcome = deliver(
                purchaseBody("key-one", "purchase", 1000L)
        );

        assertEquals(
                AppSumoWebhookService.Outcome.APPLIED,
                outcome.outcome()
        );

        assertEquals("purchase", outcome.event());

        List<AppSumoLicenseEvent> events =
                eventRepository.findAll();

        assertEquals(1, events.size());

        AppSumoLicenseEvent event = events.get(0);

        assertEquals(
                LicenseEventType.PURCHASE,
                event.getEventType()
        );

        assertEquals(
                LicenseEventProcessingStatus.APPLIED,
                event.getProcessingStatus()
        );

        assertNotNull(event.getPayloadFingerprint());
        assertEquals(64, event.getPayloadFingerprint().length());

        /*
         * A purchase carries no account information, so no licence is
         * created. The key is recorded as an unmatched key so that it
         * survives until the account linking milestone.
         */
        assertNull(event.getLicenseKeyRecord());

        assertNotNull(event.getUnmatchedLicenseKeyRecord());

        assertEquals(
                0,
                licenseRepository.count(),
                "A purchase must not create a licence."
        );
    }

    @Test
    void aDuplicateDeliveryIsDetectedAndChangesNothing() {

        deliver(purchaseBody("key-one", "purchase", 1000L));

        WebhookOutcome second = deliver(
                purchaseBody("key-one", "purchase", 1000L)
        );

        assertEquals(
                AppSumoWebhookService.Outcome.DUPLICATE,
                second.outcome()
        );

        assertEquals(
                1,
                eventRepository.count(),
                "A duplicate delivery must not add a second event."
        );
    }

    @Test
    void aDuplicateDeliveryOfAnUnlinkedEventIsDetected() {

        /*
         * The event is not linked to a key record, so the key scoped
         * unique constraint cannot detect the duplicate. The payload
         * fingerprint must.
         */
        deliver(purchaseBody("key-one", "purchase", 1000L));

        List<AppSumoLicenseEvent> events =
                eventRepository.findAll();

        assertEquals(1, events.size());

        assertNull(
                events.get(0).getLicenseKeyRecord(),
                "The event must be unlinked for this test to be "
                        + "meaningful."
        );

        WebhookOutcome second = deliver(
                purchaseBody("key-one", "purchase", 1000L)
        );

        assertEquals(
                AppSumoWebhookService.Outcome.DUPLICATE,
                second.outcome()
        );

        assertEquals(1, eventRepository.count());
    }

    @Test
    void concurrentDuplicateDeliveriesApplyTheEventExactlyOnce()
            throws Exception {

        /*
         * Two threads deliver the identical body at the same time.
         * The unique constraint over the fingerprint must stop the
         * second delivery from applying the event.
         */
        String body = purchaseBody("key-one", "purchase", 1000L);

        int threads = 8;

        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);

        AtomicInteger applied = new AtomicInteger();
        AtomicInteger duplicate = new AtomicInteger();

        ExecutorService executor = Executors.newFixedThreadPool(threads);

        try {
            for (int index = 0;
                    index < threads;
                    index++) {

                executor.submit(() -> {

                    ready.countDown();

                    try {
                        start.await();

                        WebhookOutcome outcome = deliver(body);

                        if (outcome.outcome()
                                == AppSumoWebhookService.Outcome.DUPLICATE) {
                            duplicate.incrementAndGet();
                        } else {
                            applied.incrementAndGet();
                        }

                    } catch (Exception exception) {
                        /*
                         * A unique constraint violation on a
                         * concurrent duplicate is an acceptable
                         * outcome and must not fail the test.
                         */
                    }
                });
            }

            ready.await(10, TimeUnit.SECONDS);
            start.countDown();

            executor.shutdown();

            assertTrue(
                    executor.awaitTermination(30, TimeUnit.SECONDS)
            );

        } finally {
            executor.shutdownNow();
        }

        assertEquals(
                1,
                eventRepository.count(),
                "Concurrent duplicate deliveries must record exactly one "
                        + "event."
        );

        assertTrue(
                applied.get() <= 1,
                "The event must be applied at most once."
        );
    }

    @Test
    void anActivateEventActivatesTheLinkedLicence() {

        Fixture fixture = fixture("key-one");

        WebhookOutcome outcome = deliver(
                activateBody("key-one", 2000L)
        );

        assertEquals(
                AppSumoWebhookService.Outcome.APPLIED,
                outcome.outcome()
        );

        AppSumoLicenseKey key = key(fixture);

        assertEquals(
                LicenseKeyStatus.ACTIVE,
                key.getKeyStatus()
        );

        assertNotNull(key.getActivatedAt());

        assertEquals(
                2000L,
                key.getLastEventCreatedAt()
        );

        assertEquals(
                LicenseEventType.ACTIVATE.getPriority(),
                key.getLastEventRank()
        );

        MessLicense license = license(fixture);

        assertEquals(
                LicenseStatus.ACTIVE,
                license.getLicenseStatus()
        );
    }

    @Test
    void anOutOfOrderEventIsSuperseded() {

        Fixture fixture = fixture("key-one");

        deliver(activateBody("key-one", 2000L));

        WebhookOutcome outcome = deliver(
                activateBody("key-one", 1500L)
        );

        assertEquals(
                AppSumoWebhookService.Outcome.SUPERSEDED,
                outcome.outcome()
        );

        AppSumoLicenseKey key = key(fixture);

        assertEquals(
                2000L,
                key.getLastEventCreatedAt(),
                "The watermark must not move backwards."
        );
    }

    @Test
    void aDeactivateOutranksAnActivateOnAnEqualCreatedAt() {

        Fixture fixture = fixture("key-one");

        /*
         * The activate is delivered first and the deactivate shares
         * its created_at. The deactivate has the higher priority, so
         * the licence must end up deactivated.
         */
        deliver(activateBody("key-one", 2000L));

        deliver(deactivateBody("key-one", 2000L));

        MessLicense license = license(fixture);

        assertEquals(
                LicenseStatus.DEACTIVATED,
                license.getLicenseStatus(),
                "A refund must win a tie against an activation."
        );
    }

    @Test
    void aDeactivateRevokesTheLicenceEvenWhenTheStatusIsActive() {

        Fixture fixture = fixture("key-one");

        deliver(activateBody("key-one", 2000L));

        WebhookOutcome outcome = deliver(
                deactivateBodyWithStatus("key-one", 3000L, "active")
        );

        assertEquals(
                AppSumoWebhookService.Outcome.APPLIED,
                outcome.outcome()
        );

        assertEquals(
                LicenseKeyStatus.DEACTIVATED,
                key(fixture).getKeyStatus()
        );

        assertEquals(
                LicenseStatus.DEACTIVATED,
                license(fixture).getLicenseStatus(),
                "The received license_status must not decide the "
                        + "revocation."
        );
    }

    @Test
    void anUpgradeReplacesTheKeyAndKeepsThePreviousKey() {

        Fixture fixture = fixture("key-one");

        deliver(activateBody("key-one", 2000L));

        WebhookOutcome outcome = deliver(
                replacementBody(
                        "key-two",
                        "key-one",
                        "upgrade",
                        3000L
                )
        );

        assertEquals(
                AppSumoWebhookService.Outcome.APPLIED,
                outcome.outcome()
        );

        List<AppSumoLicenseKey> keys =
                keyRepository.findByMessLicense_LicenseIdOrderByCreatedAtDesc(
                        license(fixture).getLicenseId()
                );

        assertEquals(2, keys.size());

        AppSumoLicenseKey replacementKey = replacement(fixture);

        assertNotNull(replacementKey.getPrevLicenseKey());

        assertEquals(
                key(fixture).getAppSumoLicenseKeyId(),
                replacementKey.getPrevLicenseKey()
                        .getAppSumoLicenseKeyId()
        );

        assertEquals(
                LicenseKeyStatus.DEACTIVATED,
                key(fixture).getKeyStatus(),
                "The replaced key must be deactivated."
        );

        assertEquals(
                LicenseKeyStatus.ACTIVE,
                replacementKey.getKeyStatus()
        );

        assertEquals(
                LicenseStatus.ACTIVE,
                license(fixture).getLicenseStatus()
        );
    }

    @Test
    void aDowngradeReplacesTheKeyTheSameWay() {

        Fixture fixture = fixture("key-one");

        deliver(activateBody("key-one", 2000L));

        WebhookOutcome outcome = deliver(
                replacementBody(
                        "key-two",
                        "key-one",
                        "downgrade",
                        3000L
                )
        );

        assertEquals(
                AppSumoWebhookService.Outcome.APPLIED,
                outcome.outcome()
        );

        assertEquals(
                2,
                keyRepository.count(),
                "The downgrade must create a replacement key."
        );
    }

    @Test
    void aLaterDeactivateForThePreviousKeyDoesNotRevokeTheReplacement() {

        Fixture fixture = fixture("key-one");

        deliver(activateBody("key-one", 2000L));

        deliver(replacementBody(
                "key-two",
                "key-one",
                "upgrade",
                3000L
        ));

        /*
         * AppSumo sends a deactivate for the old key after the
         * upgrade is acknowledged. It must not revoke the
         * replacement.
         */
        deliver(deactivateBody("key-one", 4000L));

        assertEquals(
                LicenseStatus.ACTIVE,
                license(fixture).getLicenseStatus(),
                "The replacement must stay active."
        );

        List<AppSumoLicenseKey> keys =
                keyRepository.findByMessLicense_LicenseIdOrderByCreatedAtDesc(
                        license(fixture).getLicenseId()
                );

        AppSumoLicenseKey replacementKey = replacement(fixture);

        assertEquals(
                LicenseKeyStatus.ACTIVE,
                replacementKey.getKeyStatus(),
                "The replacement key must stay active."
        );

        assertEquals(
                LicenseKeyStatus.DEACTIVATED,
                key(fixture).getKeyStatus()
        );
    }

    @Test
    void aMigrateEventIsRecordedAndAcknowledgedWithoutChangingState() {

        Fixture fixture = fixture("key-one");

        deliver(activateBody("key-one", 2000L));

        WebhookOutcome outcome = deliver(
                purchaseBody("key-one", "migrate", 3000L)
        );

        assertEquals(
                AppSumoWebhookService.Outcome.IGNORED,
                outcome.outcome()
        );

        assertEquals(
                "migrate",
                outcome.event()
        );

        AppSumoLicenseEvent event = eventRepository.findAll()
                .stream()
                .filter(candidate ->
                        candidate.getEventType()
                                == LicenseEventType.MIGRATE)
                .findFirst()
                .orElseThrow();

        assertEquals(
                LicenseEventProcessingStatus.IGNORED,
                event.getProcessingStatus()
        );

        assertEquals(
                LicenseStatus.ACTIVE,
                license(fixture).getLicenseStatus(),
                "A migrate event must not change the licence state."
        );

        assertEquals(
                LicenseKeyStatus.ACTIVE,
                key(fixture).getKeyStatus()
        );
    }

    @Test
    void aTestEventIsRecordedButChangesNoLicenceState() {

        Fixture fixture = fixture("key-one");

        deliver(activateBody("key-one", 2000L));

        WebhookOutcome outcome = deliver(
                testActivateBody("key-one", 3000L)
        );

        assertEquals(
                AppSumoWebhookService.Outcome.IGNORED,
                outcome.outcome()
        );

        AppSumoLicenseEvent event = eventRepository.findAll()
                .stream()
                .filter(candidate -> candidate.isTestEvent())
                .findFirst()
                .orElseThrow();

        assertEquals(
                LicenseEventProcessingStatus.IGNORED,
                event.getProcessingStatus()
        );

        AppSumoLicenseKey key = key(fixture);

        assertEquals(
                2000L,
                key.getLastEventCreatedAt(),
                "A test event must not advance the watermark."
        );

        assertEquals(
                LicenseStatus.ACTIVE,
                license(fixture).getLicenseStatus()
        );
    }

    @Test
    void aFailureLeavesNoPartialStateBehind() {

        Fixture fixture = fixture("key-one");

        deliver(activateBody("key-one", 2000L));

        long eventsBefore = eventRepository.count();

        long keysBefore = keyRepository.count();

        /*
         * Two different events for the same key, the same event type
         * and the same created_at. Their bodies differ, so their
         * fingerprints differ and the duplicate check does not catch
         * them, but the key scoped unique constraint rejects the
         * second insert. The insert of the event row happens after
         * the watermark of the key has already been read, so the
         * transaction must roll back completely.
         */
        String secondBody = activateBody("key-one", 2000L)
                .replace("\"tier\":1", "\"tier\":3");

        assertThrows(
                RuntimeException.class,
                () -> deliver(secondBody)
        );

        assertEquals(
                eventsBefore,
                eventRepository.count(),
                "The failed delivery must not leave an event row behind."
        );

        assertEquals(
                keysBefore,
                keyRepository.count(),
                "A failed delivery must not leave a key row behind."
        );

        assertEquals(
                2000L,
                key(fixture).getLastEventCreatedAt(),
                "A failed delivery must not change the watermark."
        );

        assertEquals(
                LicenseKeyStatus.ACTIVE,
                key(fixture).getKeyStatus(),
                "A failed delivery must not change the key status."
        );
    }

    @Test
    void anUnknownKeyDeactivateIsAcknowledgedAndRecorded() {

        /*
         * A validly signed deactivate for a key that never reached
         * this system must be acknowledged, because rejecting it
         * makes AppSumo retry the same body repeatedly.
         */
        WebhookOutcome outcome = deliver(
                deactivateBody("unknown-key", 2000L)
        );

        assertEquals(
                AppSumoWebhookService.Outcome.APPLIED,
                outcome.outcome()
        );

        assertEquals("deactivate", outcome.event());

        List<AppSumoUnmatchedLicenseKey> unmatched =
                unmatchedKeyRepository.findAll();

        assertEquals(
                1,
                unmatched.size(),
                "The unmatched key must be recorded."
        );

        AppSumoUnmatchedLicenseKey record = unmatched.get(0);

        assertEquals(
                cipher.lookupHash("unknown-key"),
                record.getKeyLookupHash(),
                "The key must be stored by its keyed lookup hash."
        );

        assertFalse(
                record.getKeyLookupHash().contains("unknown-key"),
                "The lookup hash must not contain the plaintext key."
        );

        assertEquals(
                2000L,
                record.getLastEventCreatedAt()
        );

        assertEquals(
                LicenseEventType.DEACTIVATE.getPriority(),
                record.getLastEventRank()
        );

        AppSumoLicenseEvent event = eventRepository.findAll()
                .stream()
                .findFirst()
                .orElseThrow();

        assertNotNull(
                event.getUnmatchedLicenseKeyRecord(),
                "The event must be linked to the unmatched key record."
        );

        assertNull(event.getLicenseKeyRecord());
    }

    @Test
    void aDuplicateUnknownKeyDeactivateIsDetected() {

        deliver(deactivateBody("unknown-key", 2000L));

        WebhookOutcome second = deliver(
                deactivateBody("unknown-key", 2000L)
        );

        assertEquals(
                AppSumoWebhookService.Outcome.DUPLICATE,
                second.outcome()
        );

        assertEquals(
                1,
                unmatchedKeyRepository.count(),
                "A duplicate delivery must not add a second unmatched key."
        );

        assertEquals(1, eventRepository.count());
    }

    @Test
    void anOlderActivateAfterAnUnknownKeyDeactivateIsSuperseded() {

        /*
         * The deactivate is delivered first. An older activate
         * arrives afterwards and must not reactivate the key.
         */
        deliver(deactivateBody("unknown-key", 3000L));

        WebhookOutcome outcome = deliver(
                activateBody("unknown-key", 2000L)
        );

        assertEquals(
                AppSumoWebhookService.Outcome.SUPERSEDED,
                outcome.outcome(),
                "An older activate must not reactivate a deactivated key."
        );

        AppSumoUnmatchedLicenseKey record =
                unmatchedKeyRepository.findAll().get(0);

        assertEquals(
                3000L,
                record.getLastEventCreatedAt(),
                "The watermark must not move backwards."
        );

        assertEquals(
                LicenseEventType.DEACTIVATE.getPriority(),
                record.getLastEventRank()
        );
    }

    @Test
    void aNewerActivateAfterAnUnknownKeyDeactivateIsApplied() {

        deliver(deactivateBody("unknown-key", 2000L));

        WebhookOutcome outcome = deliver(
                activateBody("unknown-key", 3000L)
        );

        assertEquals(
                AppSumoWebhookService.Outcome.APPLIED,
                outcome.outcome(),
                "A newer activate must be applied."
        );

        AppSumoUnmatchedLicenseKey record =
                unmatchedKeyRepository.findAll().get(0);

        assertEquals(3000L, record.getLastEventCreatedAt());

        assertEquals(
                LicenseEventType.ACTIVATE.getPriority(),
                record.getLastEventRank()
        );
    }

    @Test
    void aDeactivateOutranksAnActivateOnAnEqualCreatedAtForAnUnmatchedKey() {

        deliver(activateBody("unknown-key", 2000L));

        WebhookOutcome outcome = deliver(
                deactivateBody("unknown-key", 2000L)
        );

        assertEquals(
                AppSumoWebhookService.Outcome.APPLIED,
                outcome.outcome()
        );

        AppSumoUnmatchedLicenseKey record =
                unmatchedKeyRepository.findAll().get(0);

        assertEquals(
                LicenseEventType.DEACTIVATE.getPriority(),
                record.getLastEventRank(),
                "A refund must win a tie against an activation."
        );
    }

    @Test
    void concurrentDeliveriesOfTheSameUnknownKeyEventAreSafe()
            throws Exception {

        String body = deactivateBody("unknown-key", 2000L);

        int threads = 8;

        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(threads);

        try {
            for (int index = 0;
                    index < threads;
                    index++) {

                executor.submit(() -> {

                    ready.countDown();

                    try {
                        start.await();

                        deliver(body);

                    } catch (Exception exception) {
                        /*
                         * A unique constraint violation on a
                         * concurrent duplicate is an acceptable
                         * outcome and must not fail the test.
                         */
                    }
                });
            }

            ready.await(10, TimeUnit.SECONDS);
            start.countDown();

            executor.shutdown();

            assertTrue(
                    executor.awaitTermination(30, TimeUnit.SECONDS)
            );

        } finally {
            executor.shutdownNow();
        }

        assertEquals(
                1,
                unmatchedKeyRepository.count(),
                "Concurrent deliveries must record exactly one unmatched "
                        + "key."
        );

        assertEquals(
                1,
                eventRepository.count(),
                "Concurrent deliveries must record exactly one event."
        );
    }

    @Test
    void reconcilingAnUnmatchedKeyTransfersTheWatermark() {

        /*
         * A deactivate arrives for a key that is not linked yet.
         */
        deliver(deactivateBody("unknown-key", 2000L));

        /*
         * The key is then linked to a licence, which is what the
         * account linking milestone does.
         */
        Fixture fixture = fixture("unknown-key");

        assertTrue(
                webhookService.reconcileUnmatchedKey("unknown-key"),
                "The unmatched key must be reconciled."
        );

        AppSumoLicenseKey key = key(fixture);

        assertEquals(
                2000L,
                key.getLastEventCreatedAt(),
                "The watermark must be transferred to the linked key."
        );

        assertEquals(
                LicenseEventType.DEACTIVATE.getPriority(),
                key.getLastEventRank()
        );

        assertEquals(
                LicenseKeyStatus.DEACTIVATED,
                key.getKeyStatus(),
                "The reconciled key must not become active."
        );

        AppSumoUnmatchedLicenseKey record =
                unmatchedKeyRepository.findAll().get(0);

        assertNotNull(
                record.getReconciledAt(),
                "The unmatched record must be marked as reconciled."
        );
    }

    @Test
    void reconcilingTwiceDoesNotMoveTheWatermarkBackwards() {

        deliver(deactivateBody("unknown-key", 2000L));

        Fixture fixture = fixture("unknown-key");

        assertTrue(
                webhookService.reconcileUnmatchedKey("unknown-key")
        );

        assertFalse(
                webhookService.reconcileUnmatchedKey("unknown-key"),
                "A second reconciliation must be a no-op."
        );

        assertEquals(
                2000L,
                key(fixture).getLastEventCreatedAt()
        );
    }

    @Test
    void anOlderActivateIsSupersededAfterReconciliation() {

        deliver(deactivateBody("unknown-key", 3000L));

        Fixture fixture = fixture("unknown-key");

        webhookService.reconcileUnmatchedKey("unknown-key");

        /*
         * An older activate arrives after the key was reconciled. It
         * must not reactivate the key.
         */
        WebhookOutcome outcome = deliver(
                activateBody("unknown-key", 2000L)
        );

        assertEquals(
                AppSumoWebhookService.Outcome.SUPERSEDED,
                outcome.outcome()
        );

        assertEquals(
                LicenseKeyStatus.DEACTIVATED,
                key(fixture).getKeyStatus(),
                "The key must stay deactivated."
        );
    }

    @Test
    void reconcilingAnUnknownKeyThatIsNotLinkedYetIsANoOp() {

        deliver(deactivateBody("unknown-key", 2000L));

        assertFalse(
                webhookService.reconcileUnmatchedKey("unknown-key"),
                "A key that is still not linked cannot be reconciled."
        );
    }

    /**
     * A licence with one linked key, ready for an event to act on.
     *
     * <p>The identifiers are captured, not the entities, so that a
     * test always reads the current state from the database rather
     * than a stale in-memory object.
     */
    private record Fixture(
            Long messId,
            Long licenseId,
            Long keyId
    ) {
    }

    /**
     * Reads the current state of the licence from the database.
     */
    private MessLicense license(Fixture fixture) {

        return licenseRepository.findById(fixture.licenseId())
                .orElseThrow();
    }

    /**
     * Reads the current state of the key record from the database.
     */
    private AppSumoLicenseKey key(Fixture fixture) {

        return keyRepository.findById(fixture.keyId())
                .orElseThrow();
    }

    /**
     * Reads the replacement key of a licence.
     *
     * <p>The key records of a licence share a creation timestamp when
     * the replacement is created in the same transaction as the key it
     * replaces, so the replacement is found through the predecessor
     * link rather than through the creation order.
     */
    private AppSumoLicenseKey replacement(Fixture fixture) {

        return keyRepository
                .findByMessLicense_LicenseIdOrderByCreatedAtDesc(
                        license(fixture).getLicenseId()
                )
                .stream()
                .filter(candidate ->
                        candidate.getPrevLicenseKey() != null)
                .findFirst()
                .orElseThrow();
    }

    private Fixture fixture(String licenseKey) {

        return transaction.execute(tx -> {

            Mess mess = new Mess();
            mess.setMessName("Webhook test " + UUID.randomUUID());
            mess.setRegistrationCode(UUID.randomUUID().toString());

            entityManager.persist(mess);

            MessLicense license = new MessLicense();
            license.setMess(mess);
            license.setProvider(
                    com.smartmess.backend.enums.LicenseProvider.APPSUMO
            );
            license.setLicenseStatus(LicenseStatus.INACTIVE);

            entityManager.persist(license);

            AppSumoLicenseKey key = new AppSumoLicenseKey();
            key.setMessLicense(license);
            key.setKeyCiphertext(cipher.encrypt(licenseKey));
            key.setKeyLookupHash(cipher.lookupHash(licenseKey));
            key.setKeyStatus(LicenseKeyStatus.INACTIVE);

            entityManager.persist(key);

            entityManager.flush();

            return new Fixture(
                    mess.getMessId(),
                    license.getLicenseId(),
                    key.getAppSumoLicenseKeyId()
            );
        });
    }

    private WebhookOutcome deliver(String body) {

        byte[] rawBody = body.getBytes(StandardCharsets.UTF_8);

        return webhookService.handleWebhook(
                rawBody,
                timestamp(),
                sign(timestamp(), rawBody)
        );
    }

    private String timestamp() {
        return Long.toString(NOW.toEpochMilli());
    }

    private String sign(String timestamp, byte[] body) {

        try {
            Mac mac = Mac.getInstance("HmacSHA256");

            mac.init(new SecretKeySpec(
                    PRIVATE_KEY.getBytes(StandardCharsets.UTF_8),
                    "HmacSHA256"
            ));

            mac.update(
                    timestamp.getBytes(StandardCharsets.UTF_8)
            );

            byte[] signature = mac.doFinal(body);

            StringBuilder builder = new StringBuilder(
                    signature.length * 2
            );

            for (byte value : signature) {
                builder.append(
                        Character.forDigit((value >> 4) & 0xF, 16)
                );

                builder.append(
                        Character.forDigit(value & 0xF, 16)
                );
            }

            return builder.toString();

        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private String purchaseBody(
            String licenseKey,
            String event,
            long createdAt) {

        return "{\"license_key\":\"" + licenseKey + "\","
                + "\"event\":\"" + event + "\","
                + "\"event_timestamp\":" + createdAt + ","
                + "\"created_at\":" + createdAt + ","
                + "\"license_status\":\"inactive\","
                + "\"tier\":1}";
    }

    private String activateBody(String licenseKey, long createdAt) {

        return "{\"license_key\":\"" + licenseKey + "\","
                + "\"event\":\"activate\","
                + "\"event_timestamp\":" + createdAt + ","
                + "\"created_at\":" + createdAt + ","
                + "\"license_status\":\"inactive\","
                + "\"tier\":1}";
    }

    private String deactivateBody(String licenseKey, long createdAt) {

        return deactivateBodyWithStatus(
                licenseKey,
                createdAt,
                "deactivated"
        );
    }

    private String deactivateBodyWithStatus(
            String licenseKey,
            long createdAt,
            String status) {

        return "{\"license_key\":\"" + licenseKey + "\","
                + "\"event\":\"deactivate\","
                + "\"event_timestamp\":" + createdAt + ","
                + "\"created_at\":" + createdAt + ","
                + "\"license_status\":\"" + status + "\","
                + "\"tier\":1}";
    }

    private String replacementBody(
            String newLicenseKey,
            String previousLicenseKey,
            String event,
            long createdAt) {

        return "{\"license_key\":\"" + newLicenseKey + "\","
                + "\"prev_license_key\":\"" + previousLicenseKey + "\","
                + "\"event\":\"" + event + "\","
                + "\"event_timestamp\":" + createdAt + ","
                + "\"created_at\":" + createdAt + ","
                + "\"license_status\":\"inactive\","
                + "\"tier\":2}";
    }

    private String testActivateBody(String licenseKey, long createdAt) {

        return "{\"license_key\":\"" + licenseKey + "\","
                + "\"event\":\"activate\","
                + "\"event_timestamp\":" + createdAt + ","
                + "\"created_at\":" + createdAt + ","
                + "\"license_status\":\"inactive\","
                + "\"tier\":1,"
                + "\"test\":true}";
    }
}
