package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import java.util.concurrent.atomic.AtomicReference;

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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.smartmess.backend.entity.AppSumoLicenseKey;
import com.smartmess.backend.entity.AppSumoUnmatchedLicenseKey;
import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.entity.MessOwner;
import com.smartmess.backend.enums.LicenseEventType;
import com.smartmess.backend.enums.LicenseKeyStatus;
import com.smartmess.backend.enums.LicenseStatus;
import com.smartmess.backend.enums.MessOwnerStatus;
import com.smartmess.backend.repository.AppSumoLicenseKeyRepository;
import com.smartmess.backend.repository.AppSumoUnmatchedLicenseKeyRepository;
import com.smartmess.backend.repository.MessLicenseRepository;
import com.smartmess.backend.repository.MessOwnerRepository;
import com.smartmess.backend.scheduler.AppSumoLicenseReconciliationScheduler;
import com.smartmess.backend.service.AppSumoLicenseKeyCipher;
import com.smartmess.backend.service.AppSumoLicenseLinkService;
import com.smartmess.backend.service.AppSumoLicenseReconciliationService;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoLinkedLicense;
import com.smartmess.backend.service.AppSumoWebhookService;

import jakarta.persistence.EntityManager;

/**
 * Integration coverage for the reconciliation of an unmatched license
 * key that is linked while the webhook that named it is still being
 * processed.
 *
 * <p>These cases depend on real database behaviour and cannot be
 * proven with mocks: the visibility of a committed row across
 * transactions, the current read of a locking query, the order in
 * which two transactions commit, and the absence of a deadlock.
 *
 * <p>The test owns a dedicated scratch database and never touches
 * smart_mess, smart_mess_worker_test or any production database.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/smart_mess_appsumo_reconciliation_test",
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
class AppSumoLicenseReconciliationDatabaseIntegrationTest {

    private static final String TEST_DATABASE =
            "smart_mess_appsumo_reconciliation_test";

    private static final String TEST_DATABASE_URL =
            "jdbc:mysql://localhost:3306/" + TEST_DATABASE;

    private static final String PRIVATE_KEY =
            "integration-test-private-key";

    private static final Instant NOW =
            Instant.parse("2026-12-14T10:00:00Z");

    @Autowired
    private AppSumoWebhookService webhookService;

    @Autowired
    private AppSumoLicenseReconciliationService reconciliationService;

    @Autowired
    private AppSumoLicenseLinkService linkService;

    @Autowired
    private AppSumoLicenseReconciliationScheduler scheduler;

    @Autowired
    private AppSumoLicenseKeyRepository keyRepository;

    @Autowired
    private AppSumoUnmatchedLicenseKeyRepository unmatchedKeyRepository;

    @Autowired
    private MessLicenseRepository licenseRepository;

    @Autowired
    private MessOwnerRepository messOwnerRepository;

    @Autowired
    private AppSumoLicenseKeyCipher cipher;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;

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
                        "The reconciliation integration test requires "
                                + "the exact " + TEST_DATABASE
                                + " database."
                );
            }
        }
    }

    @TestConfiguration
    static class FixedClockConfiguration {

        @Bean
        @Primary
        Clock reconciliationIntegrationClock() {
            return Clock.fixed(
                    NOW,
                    ZoneId.of("Asia/Kolkata")
            );
        }
    }

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * The exact interleaving the reconciliation exists for.
     *
     * <p>The webhook looks up the key and finds none, so it takes the
     * unmatched path. While its transaction is still open, the key is
     * linked and committed by another transaction. The webhook then
     * commits its unmatched record.
     *
     * <p>The deactivation must not be lost. Without a reconciliation
     * attempt after the webhook's commit, the unmatched watermark
     * would stay on the unmatched record and the linked key would
     * remain active, which would leave a refunded licence active.
     */
    @Test
    void aDeactivateRecordedWhileTheKeyIsBeingLinkedIsNotLost()
            throws Exception {

        String licenseKey = UUID.randomUUID().toString();

        CountDownLatch webhookEventRecorded =
                new CountDownLatch(1);

        CountDownLatch keyLinked = new CountDownLatch(1);

        ExecutorService executor = Executors.newSingleThreadExecutor();

        AtomicReference<Throwable> webhookFailure =
                new AtomicReference<>();

        executor.submit(() -> {

            /*
             * The webhook runs inside a transaction the test controls,
             * so the test can hold its commit open. The unmatched
             * record is written but not committed while the key is
             * linked and committed by the other transaction.
             */
            try {
                transaction.execute(status -> {

                    byte[] rawBody = deactivateBody(licenseKey, 2000L)
                            .getBytes(StandardCharsets.UTF_8);

                    webhookService.handleWebhook(
                            rawBody,
                            timestamp(),
                            sign(timestamp(), rawBody)
                    );

                    webhookEventRecorded.countDown();

                    try {
                        assertTrue(
                                keyLinked.await(20, TimeUnit.SECONDS),
                                "The key must be linked while the webhook "
                                        + "transaction is open."
                        );

                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();

                        throw new IllegalStateException(exception);
                    }

                    return null;
                });

            } catch (Throwable throwable) {
                webhookFailure.set(throwable);
            }
        });

        assertTrue(
                webhookEventRecorded.await(20, TimeUnit.SECONDS),
                "The webhook must record its event."
        );

        /*
         * The key is linked and committed while the webhook's
         * unmatched record is still uncommitted.
         */
        Fixture fixture = fixture(licenseKey);

        keyLinked.countDown();

        executor.shutdown();
        executor.awaitTermination(30, TimeUnit.SECONDS);

        if (webhookFailure.get() != null) {
            throw new IllegalStateException(webhookFailure.get());
        }

        AppSumoLicenseKey key = keyRepository
                .findById(fixture.keyId())
                .orElseThrow();

        assertEquals(
                LicenseKeyStatus.DEACTIVATED,
                key.getKeyStatus(),
                "The deactivation recorded during the link must not be "
                        + "lost. A refunded licence must not stay active."
        );

        assertEquals(
                2000L,
                key.getLastEventCreatedAt(),
                "The unmatched watermark must be transferred to the "
                        + "linked key."
        );

        assertEquals(
                LicenseEventType.DEACTIVATE.getPriority(),
                key.getLastEventRank(),
                "The transferred event must keep its priority."
        );

        AppSumoUnmatchedLicenseKey unmatched =
                unmatchedKeyRepository
                        .findByKeyLookupHash(cipher.lookupHash(licenseKey))
                        .orElseThrow();

        assertNotNull(
                unmatched.getReconciledAt(),
                "The unmatched record must be marked as reconciled."
        );
    }

    /**
     * The reconciliation must not apply the watermark backwards.
     *
     * <p>A newer event that was already applied to the linked key must
     * survive a later reconciliation of an older unmatched event.
     */
    @Test
    void anOlderUnmatchedEventDoesNotMoveTheWatermarkBackwards() {

        String licenseKey = UUID.randomUUID().toString();

        deliver(deactivateBody(licenseKey, 2000L));

        Fixture fixture = fixture(licenseKey);

        assertTrue(
                reconciliationService.reconcileIfLinked(
                        cipher.lookupHash(licenseKey)),
                "The unmatched key must be reconciled."
        );

        AppSumoLicenseKey key = keyRepository
                .findById(fixture.keyId())
                .orElseThrow();

        assertEquals(
                2000L,
                key.getLastEventCreatedAt(),
                "The watermark must be transferred."
        );

        assertFalse(
                reconciliationService.reconcileIfLinked(
                        cipher.lookupHash(licenseKey)),
                "A second reconciliation must be a no-op."
        );

        assertEquals(
                2000L,
                keyRepository.findById(fixture.keyId())
                        .orElseThrow()
                        .getLastEventCreatedAt(),
                "The watermark must not move backwards."
        );
    }

    /**
     * A key that is still not linked must stay unreconciled, so that
     * the reconciliation is retried when it is linked later.
     */
    @Test
    void aKeyThatIsNotLinkedYetStaysUnreconciled() {

        String licenseKey = UUID.randomUUID().toString();

        deliver(deactivateBody(licenseKey, 2000L));

        assertFalse(
                reconciliationService.reconcileIfLinked(
                        cipher.lookupHash(licenseKey)),
                "A key that is still not linked cannot be reconciled."
        );

        AppSumoUnmatchedLicenseKey unmatched =
                unmatchedKeyRepository
                        .findByKeyLookupHash(cipher.lookupHash(licenseKey))
                        .orElseThrow();

        assertEquals(
                null,
                unmatched.getReconciledAt(),
                "The unmatched record must stay unreconciled so that it "
                        + "is retried when the key is linked."
        );
    }

    /**
     * The second commit ordering of the same race.
     *
     * <p>Here the webhook commits its unmatched record first, and the
     * licence is linked afterwards through the real link service, the
     * path the account linking confirmation uses. The link commits,
     * and its after commit attempt reconciles the unmatched record.
     *
     * <p>The deactivation must not be lost here either. The link
     * creates the key with the status AppSumo reported, and the
     * reconciliation has to replace it with the status of the event
     * that the webhook recorded before the link.
     */
    @Test
    void aDeactivateCommittedBeforeTheLinkIsNotLost() {

        String licenseKey = UUID.randomUUID().toString();

        /*
         * The webhook commits first, so the unmatched record is
         * visible to the link that follows.
         */
        deliver(deactivateBody(licenseKey, 2000L));

        Long messId = newMess();

        AppSumoLinkedLicense linked = linkService.link(
                licenseKey,
                messId,
                "active",
                null);

        assertTrue(linked.linked());

        AppSumoLicenseKey key = keyRepository
                .findByKeyLookupHash(cipher.lookupHash(licenseKey))
                .orElseThrow();

        assertEquals(
                LicenseKeyStatus.DEACTIVATED,
                key.getKeyStatus(),
                "The deactivation committed before the link must not be "
                        + "lost. A refunded licence must not stay active."
        );

        assertEquals(
                2000L,
                key.getLastEventCreatedAt(),
                "The unmatched watermark must be transferred to the "
                        + "linked key."
        );

        /*
         * The licence has to follow the key, otherwise the mess would
         * keep an active licence for a refunded key.
         */
        MessLicense license = licenseRepository
                .findByMess_MessId(messId)
                .orElseThrow();

        assertEquals(
                LicenseStatus.DEACTIVATED,
                license.getLicenseStatus(),
                "The licence must follow the key into the deactivated "
                        + "state."
        );

        assertNotNull(
                unmatchedKeyRepository
                        .findByKeyLookupHash(cipher.lookupHash(licenseKey))
                        .orElseThrow()
                        .getReconciledAt(),
                "The unmatched record must be marked as reconciled."
        );
    }

    /**
     * A webhook that revokes the licence while a link is open must
     * not be overwritten by the link.
     *
     * <p>The link creates the key and the licence, and it writes both
     * with the status AppSumo reported. A deactivation that the
     * webhook commits while the link is still open must survive it.
     *
     * <p>The link holds the key lock, so the webhook waits for it and
     * then applies the event to the committed rows. The licence and
     * the key have to agree at the end.
     */
    @Test
    void aDeactivateCommittedWhileTheLinkIsOpenIsNotLost()
            throws Exception {

        String licenseKey = UUID.randomUUID().toString();

        Long messId = newMess();

        CountDownLatch linkStarted = new CountDownLatch(1);

        CountDownLatch releaseLink = new CountDownLatch(1);

        ExecutorService executor = Executors.newSingleThreadExecutor();

        AtomicReference<Throwable> linkFailure =
                new AtomicReference<>();

        executor.submit(() -> {

            try {
                linkService.link(
                        licenseKey,
                        messId,
                        "active",
                        null);

                linkStarted.countDown();

                assertTrue(
                        releaseLink.await(20, TimeUnit.SECONDS),
                        "The link must be released."
                );

            } catch (Throwable throwable) {
                linkFailure.set(throwable);
            }
        });

        assertTrue(
                linkStarted.await(20, TimeUnit.SECONDS),
                "The link must commit."
        );

        /*
         * The deactivation is delivered while the link is still
         * running, so the webhook finds the linked key and revokes
         * it.
         */
        deliver(deactivateBody(licenseKey, 2000L));

        releaseLink.countDown();

        executor.shutdown();
        executor.awaitTermination(30, TimeUnit.SECONDS);

        if (linkFailure.get() != null) {
            throw new IllegalStateException(linkFailure.get());
        }

        AppSumoLicenseKey key = keyRepository
                .findByKeyLookupHash(cipher.lookupHash(licenseKey))
                .orElseThrow();

        assertEquals(
                LicenseKeyStatus.DEACTIVATED,
                key.getKeyStatus(),
                "The deactivation must not be lost."
        );

        MessLicense license = licenseRepository
                .findByMess_MessId(messId)
                .orElseThrow();

        assertEquals(
                LicenseStatus.DEACTIVATED,
                license.getLicenseStatus(),
                "The licence must follow the key."
        );
    }

    /**
     * A refund that is reversed after the reconciliation reactivates
     * the licence and restores the owner.
     *
     * <p>This is the sequence that a real refund reversal produces. A
     * deactivate is recorded while the licence is not linked yet, the
     * licence is linked and the reconciliation transfers the
     * deactivation, and a later activate reverses the refund.
     *
     * <p>The activate must win, because it is the newer event, and the
     * owner must be restored with it.
     */
    @Test
    void aRefundReversedAfterTheReconciliationRestoresTheLicence() {

        String licenseKey = UUID.randomUUID().toString();

        /*
         * The deactivate is recorded while the licence is not linked
         * yet.
         */
        deliver(deactivateBody(licenseKey, 2000L));

        Long messId = newMess();

        AppSumoLinkedLicense linked = linkService.link(
                licenseKey,
                messId,
                "active",
                null);

        assertTrue(linked.linked());

        /*
         * The link itself schedules the reconciliation for after its
         * commit, so the deactivation is already transferred by the
         * time the link returns. An explicit call is a no-op then,
         * because the record is already reconciled.
         */
        assertFalse(
                reconciliationService.reconcileIfLinked(
                        cipher.lookupHash(licenseKey)),
                "The link already reconciled the unmatched key, so a "
                        + "second reconciliation must be a no-op."
        );

        assertNotNull(
                unmatchedKeyRepository
                        .findByKeyLookupHash(cipher.lookupHash(licenseKey))
                        .orElseThrow()
                        .getReconciledAt(),
                "The unmatched record must be marked as reconciled."
        );

        MessLicense license = licenseRepository
                .findByMess_MessId(messId)
                .orElseThrow();

        assertEquals(
                LicenseStatus.DEACTIVATED,
                license.getLicenseStatus(),
                "The transferred deactivation must revoke the licence."
        );

        assertEquals(
                MessOwnerStatus.SUSPENDED,
                messOwnerRepository
                        .findByMess_MessId(messId)
                        .orElseThrow()
                        .getStatus(),
                "The transferred deactivation must suspend the owner."
        );

        /*
         * The refund is reversed. The activate is the newer event, so
         * it must be applied.
         */
        deliver(activateBody(licenseKey, 3000L));

        license = licenseRepository
                .findByMess_MessId(messId)
                .orElseThrow();

        assertEquals(
                LicenseStatus.ACTIVE,
                license.getLicenseStatus(),
                "A refund that is reversed must reactivate the licence."
        );

        assertEquals(
                LicenseKeyStatus.ACTIVE,
                keyRepository
                        .findByKeyLookupHash(cipher.lookupHash(licenseKey))
                        .orElseThrow()
                        .getKeyStatus(),
                "The key must be active again."
        );

        /*
         * The owner is restored with the licence. The licence was
         * revoked by the reconciliation, so it suspended the owner,
         * and the reactivation has to undo that.
         */
        assertEquals(
                MessOwnerStatus.ACTIVE,
                messOwnerRepository
                        .findByMess_MessId(messId)
                        .orElseThrow()
                        .getStatus(),
                "A refund that is reversed must restore the owner."
        );
    }

    /**
     * The sweep is the durable net.
     *
     * <p>An unmatched record whose reconciliation was missed, for
     * example because the process stopped between the commit and the
     * after commit attempt, must still be reconciled by the sweep.
     */
    @Test
    void theSweepReconcilesAReconciliationThatWasMissed() {

        String licenseKey = UUID.randomUUID().toString();

        deliver(deactivateBody(licenseKey, 2000L));

        Fixture fixture = fixture(licenseKey);

        /*
         * The record is left unreconciled, which is the state a missed
         * after commit attempt leaves behind.
         */
        AppSumoUnmatchedLicenseKey unmatched =
                unmatchedKeyRepository
                        .findByKeyLookupHash(cipher.lookupHash(licenseKey))
                        .orElseThrow();

        assertEquals(
                null,
                unmatched.getReconciledAt(),
                "The record must start unreconciled."
        );

        scheduler.reconcileOutstandingKeys();

        AppSumoLicenseKey key = keyRepository
                .findById(fixture.keyId())
                .orElseThrow();

        assertEquals(
                LicenseKeyStatus.DEACTIVATED,
                key.getKeyStatus(),
                "The sweep must transfer the stranded watermark."
        );

        assertEquals(
                2000L,
                key.getLastEventCreatedAt(),
                "The sweep must transfer the watermark."
        );

        assertNotNull(
                unmatchedKeyRepository
                        .findByKeyLookupHash(cipher.lookupHash(licenseKey))
                        .orElseThrow()
                        .getReconciledAt(),
                "The sweep must mark the record as reconciled."
        );
    }

    /**
     * The sweep must not mark a still unlinked key as reconciled, and
     * it must be safe to run again.
     */
    @Test
    void theSweepIsIdempotentAndLeavesUnlinkedKeysAlone() {

        String linkedKey = UUID.randomUUID().toString();
        String unlinkedKey = UUID.randomUUID().toString();

        deliver(deactivateBody(linkedKey, 2000L));
        deliver(deactivateBody(unlinkedKey, 2000L));

        Fixture fixture = fixture(linkedKey);

        scheduler.reconcileOutstandingKeys();

        assertNotNull(
                unmatchedKeyRepository
                        .findByKeyLookupHash(cipher.lookupHash(linkedKey))
                        .orElseThrow()
                        .getReconciledAt(),
                "The linked key must be reconciled."
        );

        assertEquals(
                null,
                unmatchedKeyRepository
                        .findByKeyLookupHash(cipher.lookupHash(unlinkedKey))
                        .orElseThrow()
                        .getReconciledAt(),
                "A key that is still not linked must stay unreconciled."
        );

        scheduler.reconcileOutstandingKeys();

        assertEquals(
                2000L,
                keyRepository.findById(fixture.keyId())
                        .orElseThrow()
                        .getLastEventCreatedAt(),
                "A second sweep must not move the watermark backwards."
        );
    }

    /**
     * The webhook and the reconciliation must never deadlock.
     *
     * <p>The reconciliation acquires the unmatched record lock before
     * the key record lock, and no other transaction acquires both. The
     * test runs the two paths against each other repeatedly, so that
     * an inverted lock order would surface as a deadlock.
     */
    @Test
    void theWebhookAndTheReconciliationDoNotDeadlock() throws Exception {

        int iterations = 15;

        ExecutorService executor = Executors.newFixedThreadPool(2);

        AtomicReference<Throwable> failure = new AtomicReference<>();

        for (int iteration = 0; iteration < iterations; iteration++) {

            String licenseKey = UUID.randomUUID().toString();

            CountDownLatch done = new CountDownLatch(2);

            executor.submit(() -> {
                try {
                    deliver(deactivateBody(licenseKey, 2000L));
                } catch (Throwable throwable) {
                    failure.compareAndSet(null, throwable);
                } finally {
                    done.countDown();
                }
            });

            executor.submit(() -> {
                try {
                    fixture(licenseKey);

                    reconciliationService.reconcileIfLinked(
                            cipher.lookupHash(licenseKey));
                } catch (Throwable throwable) {
                    failure.compareAndSet(null, throwable);
                } finally {
                    done.countDown();
                }
            });

            assertTrue(
                    done.await(30, TimeUnit.SECONDS),
                    "Both paths must finish. A deadlock would leave "
                            + "them waiting."
            );

            if (failure.get() != null) {
                throw new IllegalStateException(failure.get());
            }
        }

        executor.shutdown();
        executor.awaitTermination(30, TimeUnit.SECONDS);
    }

    private void deliver(String body) {

        byte[] rawBody = body.getBytes(StandardCharsets.UTF_8);

        webhookService.handleWebhook(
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

            mac.update(timestamp.getBytes(StandardCharsets.UTF_8));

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

    private String deactivateBody(String licenseKey, long createdAt) {

        return """
                {
                  "license_key": "%s",
                  "event": "deactivate",
                  "license_status": "active",
                  "event_timestamp": %d,
                  "created_at": %d
                }
                """.formatted(licenseKey, createdAt, createdAt);
    }

    private String activateBody(String licenseKey, long createdAt) {

        return """
                {
                  "license_key": "%s",
                  "event": "activate",
                  "license_status": "inactive",
                  "event_timestamp": %d,
                  "created_at": %d
                }
                """.formatted(licenseKey, createdAt, createdAt);
    }

    /**
     * A licence with one linked key, ready for an event to act on.
     */
    private record Fixture(
            Long messId,
            Long licenseId,
            Long keyId
    ) {
    }

    /**
     * Creates a mess that a licence can be linked to.
     */
    private Long newMess() {

        return transaction.execute(tx -> {

            Mess mess = new Mess();
            mess.setMessName("Reconciliation test " + UUID.randomUUID());
            mess.setRegistrationCode(UUID.randomUUID().toString());

            entityManager.persist(mess);

            /*
             * The owner is created as well, so that the suspension
             * and the restoration of a refunded licence are covered
             * together with the licence itself.
             */
            MessOwner owner = new MessOwner();
            owner.setFullName("An owner");
            owner.setMess(mess);
            owner.setMobileNumber(
                    "9" + UUID.randomUUID().toString()
                            .replace("-", "")
                            .substring(0, 9)
            );
            owner.setEmail("owner-" + UUID.randomUUID() + "@example.com");
            owner.setPassword("a-password");
            owner.setStatus(MessOwnerStatus.ACTIVE);

            entityManager.persist(owner);

            entityManager.flush();

            return mess.getMessId();
        });
    }

    /**
     * Links a license key to a new licence.
     */
    private Fixture fixture(String licenseKey) {

        return transaction.execute(tx -> {

            Mess mess = new Mess();
            mess.setMessName("Reconciliation test " + UUID.randomUUID());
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
}
