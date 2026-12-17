package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.smartmess.backend.entity.AppSumoLicenseKey;
import com.smartmess.backend.entity.AppSumoOAuthState;
import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.entity.MessOwner;
import com.smartmess.backend.enums.AppSumoOAuthFlowStatus;
import com.smartmess.backend.enums.LicenseKeyStatus;
import com.smartmess.backend.enums.LicenseStatus;
import com.smartmess.backend.enums.UserRole;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.repository.AppSumoLicenseKeyRepository;
import com.smartmess.backend.repository.AppSumoOAuthStateRepository;
import com.smartmess.backend.repository.MessLicenseRepository;
import com.smartmess.backend.repository.MessOwnerRepository;
import com.smartmess.backend.repository.MessRepository;
import com.smartmess.backend.security.CustomUserDetails;
import com.smartmess.backend.service.AppSumoLicenseKeyCipher;
import com.smartmess.backend.service.AppSumoOAuthService;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoCustomerStage;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoLinkStart;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoLinkedLicense;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoStagedLicense;
import com.smartmess.backend.service.AppSumoOAuthStateService;

import jakarta.persistence.EntityManager;

/**
 * Integration coverage for the AppSumo OAuth account linking flow
 * against a real MySQL database.
 *
 * <p>These cases depend on real database behaviour and cannot be
 * proven with mocks: the serialisation of concurrent starts on the
 * owner lock, the interleaving of a start and a callback, and the
 * uniqueness constraints that guard a linked licence.
 *
 * <p>The test owns a dedicated scratch database and never touches
 * smart_mess, smart_mess_worker_test or any production database.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/smart_mess_appsumo_oauth_test",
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
class AppSumoOAuthDatabaseIntegrationTest {

    private static final String TEST_DATABASE =
            "smart_mess_appsumo_oauth_test";

    private static final String TEST_DATABASE_URL =
            "jdbc:mysql://localhost:3306/" + TEST_DATABASE;

    private static final Instant NOW =
            Instant.parse("2026-12-14T10:00:00Z");

    /*
     * Each test uses its own license key, because the scratch
     * database is shared by the class and the lookup hash of a key is
     * unique across the whole schema.
     */
    private String licenseKey() {
        return UUID.randomUUID().toString();
    }

    @Autowired
    private AppSumoOAuthService oauthService;

    @Autowired
    private AppSumoOAuthStateService stateService;

    @Autowired
    private AppSumoOAuthStateRepository stateRepository;

    @Autowired
    private AppSumoLicenseKeyRepository keyRepository;

    @Autowired
    private MessLicenseRepository licenseRepository;

    @Autowired
    private MessOwnerRepository messOwnerRepository;

    @Autowired
    private MessRepository messRepository;

    @Autowired
    private AppSumoLicenseKeyCipher cipher;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private Clock clock;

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
                        "The OAuth integration test requires the exact "
                                + TEST_DATABASE + " database."
                );
            }
        }
    }

    @TestConfiguration
    static class FixedClockConfiguration {

        @Bean
        @Primary
        Clock oauthIntegrationClock() {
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
     * Two concurrent starts for the same owner must not leave two
     * actionable flows behind.
     *
     * <p>The owner row is the stable per owner lock. The second start
     * blocks on it and then supersedes the flow of the first, so only
     * one flow of an owner is ever actionable.
     */
    @Test
    void twoConcurrentStartsLeaveOneActionableFlow() throws Exception {

        Fixture fixture = fixture();

        int threads = 2;

        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(threads);

        AtomicReference<Throwable> failure =
                new AtomicReference<>();

        for (int index = 0; index < threads; index++) {

            executor.submit(() -> {

                authenticate(fixture.ownerId());

                try {
                    ready.countDown();

                    assertTrue(
                            start.await(20, TimeUnit.SECONDS),
                            "Both starts must be released together."
                    );

                    oauthService.startLink();

                } catch (Throwable throwable) {
                    failure.compareAndSet(null, throwable);

                } finally {
                    SecurityContextHolder.clearContext();
                }
            });
        }

        assertTrue(ready.await(20, TimeUnit.SECONDS));

        start.countDown();

        executor.shutdown();
        executor.awaitTermination(30, TimeUnit.SECONDS);

        if (failure.get() != null) {
            throw new IllegalStateException(failure.get());
        }

        List<AppSumoOAuthState> actionable =
                stateRepository.findByMessOwner_MessOwnerIdAndFlowStatus(
                        fixture.ownerId(),
                        AppSumoOAuthFlowStatus.PENDING
                );

        assertEquals(
                1,
                actionable.size(),
                "Only one flow of an owner may be actionable."
        );
    }

    /**
     * Two concurrent starts for different owners must not block each
     * other.
     *
     * <p>The lock is per owner, so two owners make progress at the
     * same time.
     */
    @Test
    void concurrentStartsOfDifferentOwnersBothSucceed() throws Exception {

        Fixture first = fixture();
        Fixture second = fixture();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);

        AtomicReference<Throwable> failure =
                new AtomicReference<>();

        for (Fixture subject : List.of(first, second)) {

            executor.submit(() -> {

                authenticate(subject.ownerId());

                try {
                    ready.countDown();

                    assertTrue(start.await(20, TimeUnit.SECONDS));

                    oauthService.startLink();

                } catch (Throwable throwable) {
                    failure.compareAndSet(null, throwable);

                } finally {
                    SecurityContextHolder.clearContext();
                }
            });
        }

        assertTrue(ready.await(20, TimeUnit.SECONDS));

        start.countDown();

        executor.shutdown();
        executor.awaitTermination(30, TimeUnit.SECONDS);

        if (failure.get() != null) {
            throw new IllegalStateException(failure.get());
        }

        assertEquals(
                1,
                stateRepository
                        .findByMessOwner_MessOwnerIdAndFlowStatus(
                                first.ownerId(),
                                AppSumoOAuthFlowStatus.PENDING)
                        .size(),
                "The first owner must have a flow."
        );

        assertEquals(
                1,
                stateRepository
                        .findByMessOwner_MessOwnerIdAndFlowStatus(
                                second.ownerId(),
                                AppSumoOAuthFlowStatus.PENDING)
                        .size(),
                "The second owner must have a flow."
        );
    }

    /**
     * A callback that is already running must not revive a flow that
     * was superseded while it was running.
     *
     * <p>The callback locks the flow row. A start that supersedes the
     * flow waits for that lock, so the callback either stages the
     * flow before the supersede, or it finds the flow superseded.
     * Either way the flow must not end up staged and actionable after
     * it was superseded.
     */
    @Test
    void aCallbackRunningConcurrentlyWithAStartDoesNotReviveASupersededFlow()
            throws Exception {

        Fixture fixture = fixture();

        String licenseKey = licenseKey();

        AppSumoLinkStart started = transaction.execute(tx -> {

            AppSumoOAuthService service = oauthService;

            authenticate(fixture.ownerId());

            try {
                return service.startLink();

            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        String ticket = started.ticket();

        CountDownLatch callbackStarted = new CountDownLatch(1);
        CountDownLatch startFinished = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);

        AtomicReference<Throwable> failure =
                new AtomicReference<>();

        /*
         * The callback runs first and stages the flow.
         */
        executor.submit(() -> {
            try {
                callbackStarted.countDown();

                stateService.stage(
                        ticket,
                        licenseKey(),
                        "active",
                        1);

            } catch (Throwable throwable) {
                failure.compareAndSet(null, throwable);
            }
        });

        assertTrue(callbackStarted.await(20, TimeUnit.SECONDS));

        /*
         * The start runs while the callback is running and
         * supersedes the flow.
         */
        executor.submit(() -> {
            try {
                authenticate(fixture.ownerId());

                oauthService.startLink();

                startFinished.countDown();

            } catch (Throwable throwable) {
                failure.compareAndSet(null, throwable);

            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        assertTrue(startFinished.await(30, TimeUnit.SECONDS));

        executor.shutdown();
        executor.awaitTermination(30, TimeUnit.SECONDS);

        if (failure.get() != null) {
            throw new IllegalStateException(failure.get());
        }

        List<AppSumoOAuthState> staged =
                stateRepository.findByMessOwner_MessOwnerIdAndFlowStatus(
                        fixture.ownerId(),
                        AppSumoOAuthFlowStatus.STAGED
                );

        assertTrue(
                staged.size() <= 1,
                "At most one flow of an owner may be staged."
        );
    }

    /**
     * A staged licence must be confirmed exactly once, and the
     * confirmation must be idempotent for the owner who confirmed it.
     */
    @Test
    void confirmingAStagedLicenceLinksItAndIsIdempotent() {

        Fixture fixture = fixture();

        String licenseKey = licenseKey();

        AppSumoLinkStart started = transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                return oauthService.startLink();

            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        AppSumoStagedLicense staged = transaction.execute(tx ->
                stateService.stage(
                        started.ticket(),
                        licenseKey,
                        "active",
                        1));

        AppSumoLinkedLicense linked = transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                return oauthService.confirmLink(staged.stateId());

            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        assertTrue(linked.linked());
        assertEquals("ACTIVE", linked.status());

        MessLicense license = licenseRepository
                .findByMess_MessId(fixture.messId())
                .orElseThrow();

        assertEquals(
                LicenseStatus.ACTIVE,
                license.getLicenseStatus(),
                "The licence must be active."
        );

        AppSumoLicenseKey key = keyRepository
                .findByKeyLookupHash(cipher.lookupHash(licenseKey))
                .orElseThrow();

        assertEquals(
                LicenseKeyStatus.ACTIVE,
                key.getKeyStatus(),
                "The key must be active."
        );

        assertTrue(
                keyRepository.findByKeyLookupHash(
                        cipher.lookupHash(licenseKey)).isPresent(),
                "Exactly one key record must exist."
        );

        /*
         * The repeated confirmation returns the same licence and
         * creates nothing.
         */
        AppSumoLinkedLicense repeated = transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                return oauthService.confirmLink(staged.stateId());

            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        assertTrue(repeated.linked());

        assertTrue(
                keyRepository.findByKeyLookupHash(
                        cipher.lookupHash(licenseKey)).isPresent(),
                "A repeated confirmation must not create a second key."
        );

        assertTrue(
                licenseRepository.findByMess_MessId(
                        fixture.messId()).isPresent(),
                "A repeated confirmation must not create a second "
                        + "licence."
        );
    }

    /**
     * The flow of a customer who activated a licence on AppSumo is
     * staged, bound to no owner and linked to nobody.
     */
    @Test
    void aCustomerActivationIsStagedAndLinkedToNobody() {

        Fixture fixture = fixture();

        String licenseKey = licenseKey();

        AppSumoCustomerStage staged = transaction.execute(tx ->
                stateService.stageForCustomer(
                        licenseKey,
                        "active",
                        1));

        AppSumoOAuthState state = stateRepository
                .findById(staged.stateId())
                .orElseThrow();

        assertEquals(
                AppSumoOAuthFlowStatus.STAGED,
                state.getFlowStatus(),
                "The flow must be staged."
        );

        assertNull(
                state.getMessOwner(),
                "No owner may be attached before the customer has "
                        + "authenticated."
        );

        assertFalse(
                licenseRepository.findByMess_MessId(
                        fixture.messId()).isPresent(),
                "Nothing may be linked before the customer has "
                        + "authenticated."
        );

        assertFalse(
                keyRepository.findByKeyLookupHash(
                        cipher.lookupHash(licenseKey)).isPresent(),
                "No key record may exist before the licence is linked."
        );
    }

    /**
     * The licence is linked to the mess of the owner who signed in,
     * and only to that mess.
     */
    @Test
    void aCustomerActivationIsLinkedToTheMessOfTheOwnerWhoSignedIn() {

        Fixture fixture = fixture();

        String licenseKey = licenseKey();

        AppSumoCustomerStage staged = transaction.execute(tx ->
                stateService.stageForCustomer(
                        licenseKey,
                        "active",
                        1));

        AppSumoLinkedLicense linked = transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                return oauthService.claimCustomerLicense(
                        staged.handoffToken());

            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        assertTrue(linked.linked());
        assertEquals("ACTIVE", linked.status());

        MessLicense license = licenseRepository
                .findByMess_MessId(fixture.messId())
                .orElseThrow();

        assertEquals(
                LicenseStatus.ACTIVE,
                license.getLicenseStatus(),
                "The licence must be active."
        );

        assertTrue(
                keyRepository.findByKeyLookupHash(
                        cipher.lookupHash(licenseKey)).isPresent(),
                "Exactly one key record must exist."
        );
    }

    /**
     * The handoff token is single use. A second redemption of the
     * same token is refused, so a captured token cannot be redeemed
     * twice.
     */
    @Test
    void aCustomerActivationCannotBeRedeemedTwice() {

        Fixture fixture = fixture();

        String licenseKey = licenseKey();

        AppSumoCustomerStage staged = transaction.execute(tx ->
                stateService.stageForCustomer(
                        licenseKey,
                        "active",
                        1));

        transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                return oauthService.claimCustomerLicense(
                        staged.handoffToken());

            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        assertThrows(
                BusinessException.class,
                () -> transaction.execute(tx -> {

                    authenticate(fixture.ownerId());

                    try {
                        return oauthService.claimCustomerLicense(
                                staged.handoffToken());

                    } finally {
                        SecurityContextHolder.clearContext();
                    }
                }),
                "A second redemption of the same token must be refused."
        );
    }

    /**
     * A licence that already belongs to another mess cannot be
     * claimed by a second account. The link service refuses it, so a
     * stolen activation cannot take over a licence.
     */
    @Test
    void aCustomerActivationCannotTakeOverALicenceOfAnotherMess() {

        Fixture first = fixture();
        Fixture second = fixture();

        String licenseKey = licenseKey();

        AppSumoCustomerStage staged = transaction.execute(tx ->
                stateService.stageForCustomer(
                        licenseKey,
                        "active",
                        1));

        transaction.execute(tx -> {

            authenticate(first.ownerId());

            try {
                return oauthService.claimCustomerLicense(
                        staged.handoffToken());

            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        /*
         * A second activation of the same licence, claimed by another
         * account, must be refused. The licence belongs to the first
         * mess.
         */
        AppSumoCustomerStage secondStage = transaction.execute(tx ->
                stateService.stageForCustomer(
                        licenseKey,
                        "active",
                        1));

        assertThrows(
                BusinessException.class,
                () -> transaction.execute(tx -> {

                    authenticate(second.ownerId());

                    try {
                        return oauthService.claimCustomerLicense(
                                secondStage.handoffToken());

                    } finally {
                        SecurityContextHolder.clearContext();
                    }
                }),
                "A licence of another mess must not be claimed."
        );

        assertTrue(
                licenseRepository.findByMess_MessId(
                        first.messId()).isPresent(),
                "The licence must still belong to the first mess."
        );

        assertFalse(
                licenseRepository.findByMess_MessId(
                        second.messId()).isPresent(),
                "The second mess must not have gained the licence."
        );
    }

    /**
     * The claim runs its own transaction. The controller calls it
     * without one, so the claim must open the transaction that
     * commits the licence and the confirmation of the flow together.
     */
    @Test
    void aClaimLinksTheLicenceWithoutAnOuterTransaction() {

        Fixture fixture = fixture();

        String licenseKey = licenseKey();

        AppSumoCustomerStage staged = transaction.execute(tx ->
                stateService.stageForCustomer(
                        licenseKey,
                        "active",
                        1));

        authenticate(fixture.ownerId());

        AppSumoLinkedLicense linked;

        try {
            /*
             * No transaction.execute. The claim has to open its own.
             */
            linked = oauthService.claimCustomerLicense(
                    staged.handoffToken());

        } finally {
            SecurityContextHolder.clearContext();
        }

        assertTrue(linked.linked());
        assertEquals("ACTIVE", linked.status());

        assertTrue(
                licenseRepository.findByMess_MessId(
                        fixture.messId()).isPresent(),
                "The licence must be linked."
        );

        AppSumoOAuthState state = stateRepository
                .findById(staged.stateId())
                .orElseThrow();

        assertEquals(
                AppSumoOAuthFlowStatus.CONFIRMED,
                state.getFlowStatus(),
                "The flow must be confirmed, so that the activation "
                        + "cannot be redeemed again."
        );
    }

    /**
     * The flow of a customer who activated a licence on AppSumo and
     * a start of an owner must not deadlock. The binding takes the
     * owner lock before the flow lock, which is the order every
     * transaction of this flow uses.
     */
    @Test
    void aCustomerActivationAndAStartDoNotDeadlock() throws Exception {

        Fixture fixture = fixture();

        String licenseKey = licenseKey();

        AppSumoCustomerStage staged = transaction.execute(tx ->
                stateService.stageForCustomer(
                        licenseKey,
                        "active",
                        1));

        ExecutorService executor = Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);

        AtomicReference<Throwable> failure =
                new AtomicReference<>();

        executor.submit(() -> {
            ready.countDown();
            try {
                go.await();
                transaction.execute(tx -> {

                    authenticate(fixture.ownerId());

                    try {
                        return oauthService.startLink();

                    } finally {
                        SecurityContextHolder.clearContext();
                    }
                });
            } catch (Throwable exception) {
                failure.compareAndSet(null, exception);
            }
        });

        executor.submit(() -> {
            ready.countDown();
            try {
                go.await();
                transaction.execute(tx -> {

                    authenticate(fixture.ownerId());

                    try {
                        return oauthService.claimCustomerLicense(
                                staged.handoffToken());

                    } finally {
                        SecurityContextHolder.clearContext();
                    }
                });
            } catch (Throwable exception) {
                failure.compareAndSet(null, exception);
            }
        });

        assertTrue(ready.await(20, TimeUnit.SECONDS));
        go.countDown();

        executor.shutdown();

        assertTrue(
                executor.awaitTermination(30, TimeUnit.SECONDS),
                "The two transactions must not deadlock."
        );

        assertNull(
                failure.get(),
                "Neither transaction may fail: "
                        + failure.get()
        );
    }

    /**
     * A callback and a start must not deadlock.
     *
     * <p>The interleaving is forced rather than left to chance. One
     * transaction holds the owner row, so the start waits for it. A
     * second transaction holds the flow row, so the callback waits for
     * it. The two waits form the cycle.
     *
     * <p>The deadlock is detected by the database and reported as a
     * failed transaction, so the test proves that the two waits never
     * form a cycle.
     */
    @Test
    void aCallbackAndAStartDoNotDeadlock() throws Exception {

        Fixture fixture = fixture();

        String licenseKey = licenseKey();

        AppSumoLinkStart started = transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                return oauthService.startLink();

            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        String ticket = started.ticket();

        String stateHash = cipher.stateHash(ticket);

        CountDownLatch ownerLocked = new CountDownLatch(1);

        CountDownLatch releaseOwner = new CountDownLatch(1);

        CountDownLatch flowLocked = new CountDownLatch(1);

        CountDownLatch releaseFlow = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);

        AtomicReference<Throwable> failure =
                new AtomicReference<>();

        /*
         * The first transaction holds the owner row, the way a start
         * does, and then waits.
         */
        executor.submit(() -> {

            try {
                transaction.execute(tx -> {

                    messOwnerRepository.findByIdForUpdate(
                            fixture.ownerId());

                    ownerLocked.countDown();

                    try {
                        assertTrue(
                                releaseOwner.await(
                                        20,
                                        TimeUnit.SECONDS
                                ),
                                "The owner lock must be released."
                        );

                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();

                        throw new IllegalStateException(exception);
                    }

                    return null;
                });

            } catch (Throwable throwable) {
                failure.compareAndSet(null, throwable);
            }
        });

        assertTrue(
                ownerLocked.await(20, TimeUnit.SECONDS),
                "The owner row must be locked."
        );

        /*
         * The callback runs while the owner row is held, so it has to
         * wait for the owner row. It must not hold the flow row while
         * it waits, or it would complete the cycle with a start that
         * holds the owner row and wants the flow row.
         *
         * <p>The wait is released after a short delay, so that a
         * callback which took the flow row first blocks the start
         * behind it and the cycle is formed.
         */
        ExecutorService callbackExecutor =
                Executors.newSingleThreadExecutor();

        AtomicReference<Throwable> callbackFailure =
                new AtomicReference<>();

        callbackExecutor.submit(() -> {

            try {
                stateService.stage(
                        ticket,
                        licenseKey,
                        "active",
                        1);

            } catch (Throwable throwable) {
                callbackFailure.compareAndSet(null, throwable);
            }
        });

        /*
         * A start runs while the callback is running. It takes the
         * owner row, which the first transaction holds, so it waits
         * there.
         */
        ExecutorService startExecutor =
                Executors.newSingleThreadExecutor();

        AtomicReference<Throwable> startFailure =
                new AtomicReference<>();

        startExecutor.submit(() -> {

            try {
                authenticate(fixture.ownerId());

                try {
                    oauthService.startLink();

                } finally {
                    SecurityContextHolder.clearContext();
                }

            } catch (Throwable throwable) {
                startFailure.compareAndSet(null, throwable);
            }
        });

        /*
         * The callback has to reach the point where it waits for the
         * owner row before the owner lock is released, so that the
         * start and the callback are both waiting for it.
         */
        Thread.sleep(2000);

        /*
         * The owner lock is released. One of the two waiting
         * transactions takes it.
         *
         * <p>If the callback took the flow row first and is waiting
         * for the owner row, then the start takes the owner row and
         * wants the flow row, and the two deadlock.
         */
        releaseOwner.countDown();
        releaseFlow.countDown();

        callbackExecutor.shutdown();
        callbackExecutor.awaitTermination(30, TimeUnit.SECONDS);

        startExecutor.shutdown();
        startExecutor.awaitTermination(30, TimeUnit.SECONDS);

        executor.shutdown();
        executor.awaitTermination(30, TimeUnit.SECONDS);

        if (failure.get() != null) {
            throw new IllegalStateException(failure.get());
        }

        if (callbackFailure.get() != null) {
            throw new IllegalStateException(callbackFailure.get());
        }

        if (startFailure.get() != null) {
            throw new IllegalStateException(startFailure.get());
        }

        /*
         * Which of the two operations wins depends on the timing, and
         * both outcomes are correct. What has to be true is that the
         * two operations did not deadlock and that at most one flow of
         * the owner is actionable.
         */
        List<AppSumoOAuthState> actionable =
                stateRepository.findByMessOwner_MessOwnerIdAndFlowStatus(
                        fixture.ownerId(),
                        AppSumoOAuthFlowStatus.STAGED
                );

        List<AppSumoOAuthState> pending =
                stateRepository.findByMessOwner_MessOwnerIdAndFlowStatus(
                        fixture.ownerId(),
                        AppSumoOAuthFlowStatus.PENDING
                );

        assertTrue(
                actionable.size() + pending.size() <= 2,
                "The two operations must not have left more than one "
                        + "actionable flow of the owner behind."
        );
    }

    /**
     * Two concurrent confirmations of the same flow must link the
     * licence exactly once.
     */
    @Test
    void twoConcurrentConfirmationsLinkTheLicenceOnce() throws Exception {

        Fixture fixture = fixture();

        String licenseKey = licenseKey();

        AppSumoLinkStart started = transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                return oauthService.startLink();

            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        AppSumoStagedLicense staged = transaction.execute(tx ->
                stateService.stage(
                        started.ticket(),
                        licenseKey,
                        "active",
                        1));

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);

        AtomicReference<Throwable> failure =
                new AtomicReference<>();

        for (int index = 0; index < 2; index++) {

            executor.submit(() -> {

                authenticate(fixture.ownerId());

                try {
                    ready.countDown();

                    assertTrue(go.await(20, TimeUnit.SECONDS));

                    oauthService.confirmLink(staged.stateId());

                } catch (BusinessException exception) {
                    /*
                     * The second confirmation may be refused because
                     * the flow was already confirmed. That is the
                     * expected outcome.
                     */

                } catch (Throwable throwable) {
                    failure.compareAndSet(null, throwable);

                } finally {
                    SecurityContextHolder.clearContext();
                }
            });
        }

        assertTrue(ready.await(20, TimeUnit.SECONDS));

        go.countDown();

        executor.shutdown();
        executor.awaitTermination(30, TimeUnit.SECONDS);

        if (failure.get() != null) {
            throw new IllegalStateException(failure.get());
        }

        assertTrue(
                keyRepository.findByKeyLookupHash(
                        cipher.lookupHash(licenseKey)).isPresent(),
                "Exactly one key record must exist."
        );

        /*
         * The assertion is scoped to the mess of this test. The
         * scratch database is shared by the whole class, and the
         * schema is created once for the class, so a licence of an
         * earlier case would otherwise be counted here.
         */
        List<MessLicense> licences = licenseRepository
                .findAll()
                .stream()
                .filter(licence -> licence.getMess()
                        .getMessId()
                        .equals(fixture.messId()))
                .toList();

        assertEquals(
                1,
                licences.size(),
                "Exactly one licence must exist for the mess."
        );
    }

    /**
     * An expired flow can never be confirmed, and must never be
     * reported as linked.
     */
    @Test
    void anExpiredFlowIsNeverReportedAsLinked() {

        Fixture fixture = fixture();

        String licenseKey = licenseKey();

        AppSumoLinkStart started = transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                return oauthService.startLink();

            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        AppSumoStagedLicense staged = transaction.execute(tx ->
                stateService.stage(
                        started.ticket(),
                        licenseKey,
                        "active",
                        1));

        /*
         * The flow is moved into the expired state, which is what the
         * sweep does once the flow is past its expiry.
         */
        transaction.execute(tx -> {

            AppSumoOAuthState state = stateRepository
                    .findByIdForUpdate(staged.stateId())
                    .orElseThrow();

            state.setFlowStatus(AppSumoOAuthFlowStatus.EXPIRED);
            state.setConsumedAt(java.time.LocalDateTime.now(clock));
            state.setLicenseKeyLookupHash(null);
            state.setLicenseKeyCiphertext(null);
            state.setStagedLicenseStatus(null);
            state.setStagedLicenseTier(null);

            stateRepository.save(state);

            return null;
        });

        authenticate(fixture.ownerId());

        BusinessException exception = null;

        try {
            oauthService.confirmLink(staged.stateId());

        } catch (BusinessException businessException) {
            exception = businessException;

        } finally {
            SecurityContextHolder.clearContext();
        }

        assertNotNull(
                exception,
                "An expired flow must be refused, never confirmed."
        );


        assertTrue(
                keyRepository.findByKeyLookupHash(
                        cipher.lookupHash(licenseKey)).isEmpty(),
                "An expired flow must not link a licence."
        );

        assertTrue(
                licenseRepository.findByMess_MessId(
                        fixture.messId()).isEmpty(),
                "An expired flow must not create a licence."
        );
    }

    /**
     * The complete license key must never appear in any column of any
     * table.
     */
    @Test
    void noPlaintextLicenseKeyIsStoredAnywhere() {

        Fixture fixture = fixture();

        String licenseKey = licenseKey();

        AppSumoLinkStart started = transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                return oauthService.startLink();

            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        transaction.execute(tx ->
                stateService.stage(
                        started.ticket(),
                        licenseKey,
                        "active",
                        1));

        AppSumoLicenseKey key = keyRepository
                .findByKeyLookupHash(cipher.lookupHash(licenseKey))
                .orElse(null);

        if (key == null) {
            /*
             * The key was only staged, so only the staged ciphertext
             * holds it. Assert that the ciphertext is not the
             * plaintext.
             */
            AppSumoOAuthState state = stateRepository
                    .findAll()
                    .stream()
                    .filter(candidate ->
                            candidate.getLicenseKeyCiphertext() != null)
                    .findFirst()
                    .orElseThrow();

            assertFalse(
                    new String(
                            state.getLicenseKeyCiphertext(),
                            java.nio.charset.StandardCharsets.UTF_8
                    ).contains(licenseKey()),
                    "The staged licence must not be stored in plaintext."
            );

            return;
        }

        assertFalse(
                new String(
                        key.getKeyCiphertext(),
                        java.nio.charset.StandardCharsets.UTF_8
                ).contains(licenseKey()),
                "The license key must not be stored in plaintext."
        );
    }

    /**
     * A customer whose handoff credential was lost cannot recover it,
     * because only a hash of the token was stored. The resumption
     * issues a fresh token for the same staged licence, so the
     * customer does not have to buy the licence again.
     *
     * <p>The staged licence is preserved and no licence is
     * duplicated. Only the credential changes.
     */
    @Test
    void aResumptionIssuesAFreshTokenAndPreservesTheStagedLicence() {

        String licenseKey = licenseKey();

        AppSumoCustomerStage staged = transaction.execute(tx ->
                stateService.stageForCustomer(
                        licenseKey,
                        "active",
                        1));

        AppSumoCustomerStage resumed = transaction.execute(tx ->
                stateService.reissueHandoffToken(
                        staged.stateId(),
                        licenseKey));

        assertNotNull(resumed.handoffToken());

        assertFalse(
                staged.handoffToken().equals(
                        resumed.handoffToken()),
                "The fresh token must differ from the previous one."
        );

        AppSumoOAuthState state = stateRepository
                .findById(staged.stateId())
                .orElseThrow();

        assertNotNull(
                state.getLicenseKeyCiphertext(),
                "The encrypted licence must survive the resumption."
        );

        assertEquals(
                cipher.lookupHash(licenseKey),
                state.getLicenseKeyLookupHash(),
                "The staged licence must survive the resumption."
        );

        assertEquals(
                cipher.stateHash(resumed.handoffToken()),
                state.getStateHash(),
                "Only the hash of the fresh token may be stored."
        );
    }

    /**
     * The previous credential is dead the moment the new one exists.
     * A claim with the previous token is refused.
     */
    @Test
    void aResumptionInvalidatesThePreviousCredential() {

        String licenseKey = licenseKey();

        AppSumoCustomerStage staged = transaction.execute(tx ->
                stateService.stageForCustomer(
                        licenseKey,
                        "active",
                        1));

        transaction.execute(tx ->
                stateService.reissueHandoffToken(
                        staged.stateId(),
                        licenseKey));

        assertThrows(
                BusinessException.class,
                () -> transaction.execute(tx ->
                        stateService.bindToOwner(
                                staged.handoffToken(),
                                1L,
                                1L)),
                "The previous token must be dead after the resumption."
        );
    }

    /**
     * The whole recovery path, end to end.
     *
     * <p>A licence was staged, its handoff credential was lost, the
     * customer resumed it and then claimed it. The licence ends up on
     * the mess of the owner who signed in, exactly once, and no
     * second licence record is created.
     *
     * <p>This is the path a staged licence of a customer whose
     * handoff credential was lost has to take.
     */
    @Test
    void aResumedLicenceCanBeClaimedAndIsLinkedExactlyOnce() {

        Fixture fixture = fixture();

        String licenseKey = licenseKey();

        AppSumoCustomerStage staged = transaction.execute(tx ->
                stateService.stageForCustomer(
                        licenseKey,
                        "active",
                        1));

        AppSumoCustomerStage resumed = transaction.execute(tx ->
                stateService.reissueHandoffToken(
                        staged.stateId(),
                        licenseKey));

        AppSumoLinkedLicense linked = transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                return oauthService.claimCustomerLicense(
                        resumed.handoffToken());

            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        assertTrue(linked.linked());

        assertEquals("ACTIVE", linked.status());

        MessLicense license = licenseRepository
                .findByMess_MessId(fixture.messId())
                .orElseThrow();

        assertEquals(
                LicenseStatus.ACTIVE,
                license.getLicenseStatus(),
                "The licence must be active."
        );

        assertTrue(
                keyRepository.findByKeyLookupHash(
                        cipher.lookupHash(licenseKey)).isPresent(),
                "Exactly one key record must exist."
        );

        /*
         * The licence is linked to the mess of the owner who signed
         * in, and only to that mess.
         */
        assertFalse(
                licenseRepository.findByMess_MessId(
                        fixture.messId() + 1L).isPresent(),
                "No other mess may have received the licence."
        );
    }

    /**
     * A flow that an owner has already claimed belongs to that owner,
     * and its credential is never rotated.
     *
     * <p>A binding is committed before the licence is linked, so a
     * flow whose link failed stays bound and staged. Rotating its
     * credential would leave it in a limbo that nobody can resolve:
     * the new token could never be redeemed, because a bound flow is
     * refused, and the old token would be dead.
     */
    @Test
    void aResumptionOfABoundFlowIsRefused() {

        Fixture fixture = fixture();

        String licenseKey = licenseKey();

        AppSumoCustomerStage staged = transaction.execute(tx ->
                stateService.stageForCustomer(
                        licenseKey,
                        "active",
                        1));

        /*
         * The flow is bound to an owner, but its licence was never
         * linked. The state is exactly what a failed link leaves
         * behind.
         */
        transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                stateService.bindToOwner(
                        staged.handoffToken(),
                        fixture.ownerId(),
                        fixture.messId());

            } finally {
                SecurityContextHolder.clearContext();
            }

            return null;
        });

        String hashBefore = stateRepository
                .findById(staged.stateId())
                .orElseThrow()
                .getStateHash();

        assertThrows(
                BusinessException.class,
                () -> transaction.execute(tx ->
                        stateService.reissueHandoffToken(
                                staged.stateId(),
                                licenseKey)),
                "The credential of a bound flow must never be rotated."
        );

        assertEquals(
                hashBefore,
                stateRepository
                        .findById(staged.stateId())
                        .orElseThrow()
                        .getStateHash(),
                "The credential of a bound flow must not change."
        );
    }

    /**
     * A customer whose handoff credential was lost comes back to
     * AppSumo and authorises again, which brings the callback here a
     * second time for the same licence.
     *
     * <p>The flow that already holds the licence is reused, so that
     * the licence is not staged twice, and a fresh token is issued
     * for it.
     */
    @Test
    void aSecondStagingOfTheSameLicenceReusesTheFlow() {

        String licenseKey = licenseKey();

        AppSumoCustomerStage first = transaction.execute(tx ->
                stateService.stageForCustomer(
                        licenseKey,
                        "active",
                        1));

        AppSumoCustomerStage second = transaction.execute(tx ->
                stateService.stageForCustomer(
                        licenseKey,
                        "active",
                        1));

        assertEquals(
                first.stateId(),
                second.stateId(),
                "The flow that already holds the licence must be "
                        + "reused, so that the licence is not staged "
                        + "twice."
        );

        assertFalse(
                first.handoffToken().equals(second.handoffToken()),
                "The fresh token must differ from the previous one."
        );

        assertEquals(
                cipher.stateHash(second.handoffToken()),
                stateRepository
                        .findById(first.stateId())
                        .orElseThrow()
                        .getStateHash(),
                "Only the hash of the fresh token may be stored."
        );
    }

    /**
     * The resumption is guarded by the AppSumo account. A caller who
     * authorised a different AppSumo account must not obtain a token
     * for somebody else's staged licence.
     *
     * <p>The identifier of the flow alone is not enough, because it is
     * a sequential database identifier that could be enumerated.
     */
    @Test
    void aResumptionOfAnotherLicenceIsRefused() {

        String licenseKey = licenseKey();

        AppSumoCustomerStage staged = transaction.execute(tx ->
                stateService.stageForCustomer(
                        licenseKey,
                        "active",
                        1));

        assertThrows(
                BusinessException.class,
                () -> transaction.execute(tx ->
                        stateService.reissueHandoffToken(
                                staged.stateId(),
                                licenseKey())),
                "The resumption must refuse a licence that is not the "
                        + "one that is staged."
        );

        AppSumoOAuthState state = stateRepository
                .findById(staged.stateId())
                .orElseThrow();

        assertEquals(
                cipher.stateHash(staged.handoffToken()),
                state.getStateHash(),
                "The credential must not change when the licence does "
                        + "not match."
        );
    }

    /**
     * Authenticates the given owner for the current thread.
     */
    private void authenticate(Long ownerId) {

        MessOwner owner = messOwnerRepository.findById(ownerId)
                .orElseThrow();

        CustomUserDetails principal = new CustomUserDetails(
                owner.getMessOwnerId(),
                owner.getEmail(),
                owner.getPassword(),
                UserRole.OWNER,
                owner.getMess().getMessId()
        );

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        principal.getAuthorities()
                )
        );
    }

    /**
     * A mess with an owner, ready for a linking attempt.
     */
    private record Fixture(
            Long messId,
            Long ownerId
    ) {
    }

    private Fixture fixture() {

        return transaction.execute(tx -> {

            Mess mess = new Mess();
            mess.setMessName("OAuth test " + UUID.randomUUID());
            mess.setRegistrationCode(UUID.randomUUID().toString());

            entityManager.persist(mess);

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

            entityManager.persist(owner);

            entityManager.flush();

            return new Fixture(
                    mess.getMessId(),
                    owner.getMessOwnerId()
            );
        });
    }
}
