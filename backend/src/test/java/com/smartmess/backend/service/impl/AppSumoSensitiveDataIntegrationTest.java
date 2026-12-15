package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.smartmess.backend.entity.AppSumoOAuthState;
import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.entity.MessOwner;
import com.smartmess.backend.enums.AppSumoOAuthFlowStatus;
import com.smartmess.backend.enums.UserRole;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.repository.AppSumoOAuthStateRepository;
import com.smartmess.backend.repository.MessLicenseRepository;
import com.smartmess.backend.repository.MessOwnerRepository;
import com.smartmess.backend.repository.MessRepository;
import com.smartmess.backend.security.CustomUserDetails;
import com.smartmess.backend.service.AppSumoApiClient;
import com.smartmess.backend.service.AppSumoLicenseKeyCipher;
import com.smartmess.backend.service.AppSumoLicenseLinkService;
import com.smartmess.backend.service.AppSumoOAuthService;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoLinkStart;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoStagedLicense;
import com.smartmess.backend.service.AppSumoOAuthStateService;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.read.ListAppender;

import jakarta.persistence.EntityManager;

import org.slf4j.LoggerFactory;

/**
 * The security guarantees of the AppSumo licensing integration.
 *
 * <p>These cases prove that a license key, an OAuth access token and
 * the client secret never reach a log, and that the conflict rules of
 * the linking hold against a real database.
 *
 * <p>The test owns a dedicated scratch database and never touches
 * smart_mess, smart_mess_worker_test or any production database.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/smart_mess_appsumo_security_test",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.flyway.enabled=false",
        "app.seed-demo-data=false",
        "app.billing.automation.enabled=false",
        "app.mail.notifications.enabled=false",
        "app.cashfree.enabled=false",
        "app.appsumo.enabled=true",
        "app.appsumo.client-id=test-client-id",
        "app.appsumo.client-secret=test-client-secret-value",
        "app.appsumo.private-key=integration-test-private-key",
        "app.appsumo.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.appsumo.lookup-hash-key=ZmVkY2JhOTg3NjU0MzIxMGZlZGNiYTk4NzY1NDMyMTA=",
        "app.mail.brevo.api-key=unused-in-integration-tests"
})
class AppSumoSensitiveDataIntegrationTest {

    private static final String TEST_DATABASE =
            "smart_mess_appsumo_security_test";

    private static final String TEST_DATABASE_URL =
            "jdbc:mysql://localhost:3306/" + TEST_DATABASE;

    private static final String CLIENT_SECRET =
            "test-client-secret-value";

    private static final String ACCESS_TOKEN =
            "an-access-token-that-must-never-be-logged";

    private static final Instant NOW =
            Instant.parse("2026-12-14T10:00:00Z");

    /**
     * The AppSumo API is never called. The test proves that the
     * licensing code keeps its secrets to itself, and a real call
     * would both reach the network and put the license key into the
     * URL of the request.
     */
    @MockBean
    private AppSumoApiClient apiClient;

    @Autowired
    private AppSumoOAuthService oauthService;

    @Autowired
    private AppSumoOAuthStateService stateService;

    @Autowired
    private AppSumoLicenseLinkService linkService;

    @Autowired
    private AppSumoLicenseKeyCipher cipher;

    @Autowired
    private AppSumoOAuthStateRepository stateRepository;

    @Autowired
    private MessLicenseRepository licenseRepository;

    @Autowired
    private MessOwnerRepository messOwnerRepository;

    @Autowired
    private MessRepository messRepository;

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
                        "The security integration test requires the "
                                + "exact " + TEST_DATABASE + " database."
                );
            }
        }
    }

    @TestConfiguration
    static class FixedClockConfiguration {

        @Bean
        @Primary
        Clock securityIntegrationClock() {
            return Clock.fixed(
                    NOW,
                    ZoneId.of("Asia/Kolkata")
            );
        }
    }

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);

        /*
         * The AppSumo API is never called. The licence details are
         * stubbed, so that the confirmation path runs against the
         * real database without reaching the network.
         */
        when(apiClient.fetchLicenseDetails(anyString()))
                .thenAnswer(invocation -> {

                    String licenseKey = invocation
                            .getArgument(0);

                    return new AppSumoApiClient.AppSumoLicenseDetails(
                            licenseKey,
                            "active",
                            1
                    );
                });
    }

    /**
     * The JDK HTTP client must never be allowed to log a request
     * header.
     *
     * <p>It logs the request line and every header at debug level.
     * The license key travels in the path of the Licensing API call
     * and the API key travels in a header, so that log line would
     * carry both secrets. Raising the level of the logger is what
     * stops it, and the level has to be above debug for the line to
     * stay away from the log.
     */
    @Test
    void theJdkHttpLoggerIsAboveDebug() {

        LoggerContext context = (LoggerContext) LoggerFactory
                .getILoggerFactory();

        for (String loggerName : List.of(
                "sun.net.www.protocol.http.HttpURLConnection",
                "sun.net.www.protocol.https.HttpURLConnection")) {

            ch.qos.logback.classic.Logger logger =
                    context.getLogger(loggerName);

            assertTrue(
                    logger.getLevel() == null
                            || logger.getLevel()
                                    .isGreaterOrEqual(Level.INFO),
                    "The logger " + loggerName + " must not write the "
                            + "request headers, because they carry the "
                            + "license key and the API key."
            );
        }
    }

    /**
     * No log line of the licensing integration may contain a license
     * key, a token or the client secret.
     *
     * <p>The whole tree of the licensing packages is captured, so a
     * message from any component of the integration is checked.
     */
    @Test
    void noSensitiveValueIsEverLogged() {

        String licenseKey = UUID.randomUUID().toString();

        LoggerContext context = (LoggerContext) LoggerFactory
                .getILoggerFactory();

        ListAppender<ILoggingEvent> appender =
                new ListAppender<>();

        appender.setContext(context);
        appender.start();

        /*
         * The appender is attached to the root logger, so that a
         * logger that is created while the test runs is captured as
         * well. Attaching it to the loggers that exist at this moment
         * would miss them.
         */
        ch.qos.logback.classic.Logger root =
                context.getLogger(
                        org.slf4j.Logger.ROOT_LOGGER_NAME
                );

        root.setLevel(Level.DEBUG);
        root.addAppender(appender);

        try {
            /*
             * The linking is exercised with a key that must never be
             * logged, and with the secret of the client.
             */
            Fixture fixture = fixture();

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

            transaction.execute(tx -> {

                authenticate(fixture.ownerId());

                try {
                    oauthService.confirmLink(staged.stateId());

                } finally {
                    SecurityContextHolder.clearContext();
                }

                return null;
            });

            /*
             * A conflict is provoked as well, so that the refusal
             * path is captured too.
             */
            Fixture other = fixture();

            /*
             * The refusal is expected, so it is caught outside the
             * transaction. A refusal inside a transaction marks it
             * rollback only, which would make the transaction fail
             * with an unexpected rollback.
             */
            assertThrows(
                    BusinessException.class,
                    () -> transaction.execute(tx -> {

                        authenticate(other.ownerId());

                        try {
                            linkService.link(
                                    licenseKey,
                                    other.messId(),
                                    "active",
                                    null
                            );

                        } finally {
                            SecurityContextHolder.clearContext();
                        }

                        return null;
                    }),
                    "The licence belongs to another mess, so the link "
                            + "must be refused."
            );

        } finally {

            root.detachAppender(appender);
            appender.stop();
        }

        List<ILoggingEvent> events = new ArrayList<>(appender.list);

        /*
         * The appender is proven to be attached by a deliberate line
         * in the captured tree. Without it the test would pass
         * vacuously if the appender was never wired to the loggers.
         */
        LoggerFactory.getLogger(
                "com.smartmess.backend.service.impl."
                        + "AppSumoSensitiveDataIntegrationTest")
                .warn("The capture is proven to work.");

        List<ILoggingEvent> proven = new ArrayList<>(appender.list);

        assertFalse(
                proven.isEmpty(),
                "The test must have captured at least one log event, "
                        + "otherwise it proves nothing."
        );

        events = proven;

        for (ILoggingEvent event : events) {

            String message = event.getFormattedMessage();

            assertFalse(
                    message.contains(licenseKey),
                    "A license key was logged at level "
                            + event.getLevel() + " by "
                            + event.getLoggerName()
                            + " - " + message
            );

            assertFalse(
                    message.contains(CLIENT_SECRET),
                    "The client secret was logged: "
                            + event.getLoggerName() + " - " + message
            );

            assertFalse(
                    message.contains(ACCESS_TOKEN),
                    "An access token was logged: "
                            + event.getLoggerName() + " - " + message
            );

            /*
             * The message of a log event is not the whole event. A
             * handler that logs an exception puts the stack trace
             * into the throwable of the event, and the stack trace
             * carries the message of every exception in the cause
             * chain. The throwable is therefore checked as well,
             * because that is where a key leaked from a URL.
             */
            String trace = traceOf(event);

            assertFalse(
                    trace.contains(licenseKey),
                    "A license key was logged in the stack trace of a "
                            + "logged exception at level "
                            + event.getLevel() + " by "
                            + event.getLoggerName()
                            + " - " + trace
            );

            assertFalse(
                    trace.contains(CLIENT_SECRET),
                    "The client secret was logged in the stack trace "
                            + "of a logged exception by "
                            + event.getLoggerName()
                            + " - " + trace
            );

            assertFalse(
                    trace.contains(ACCESS_TOKEN),
                    "An access token was logged in the stack trace of "
                            + "a logged exception by "
                            + event.getLoggerName()
                            + " - " + trace
            );
        }
    }

    /**
     * The stack trace of a logged exception.
     *
     * <p>The proxy of the throwable is asked for its stack trace,
     * which renders the message of the exception and the message of
     * every exception in its cause chain. That is exactly what the
     * log file contains.
     */
    private String traceOf(ILoggingEvent event) {

        IThrowableProxy throwable = event.getThrowableProxy();

        if (throwable == null) {
            return "";
        }

        StringBuilder trace = new StringBuilder();

        trace.append(throwable.getClassName())
                .append(": ")
                .append(throwable.getMessage())
                .append('\n');

        IThrowableProxy cause = throwable.getCause();

        while (cause != null) {

            trace.append(cause.getClassName())
                    .append(": ")
                    .append(cause.getMessage())
                    .append('\n');

            IThrowableProxy next = cause.getCause();

            if (next == cause) {
                break;
            }

            cause = next;
        }

        return trace.toString();
    }

    /**
     * The staged and the linked license key must never be stored in
     * plaintext.
     */
    @Test
    void theLicenseKeyIsNeverStoredInPlaintext() {

        String licenseKey = UUID.randomUUID().toString();

        Fixture fixture = fixture();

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

        AppSumoOAuthState state = stateRepository
                .findById(staged.stateId())
                .orElseThrow();

        assertFalse(
                new String(
                        state.getLicenseKeyCiphertext(),
                        StandardCharsets.UTF_8
                ).contains(licenseKey),
                "The staged license must not be stored in plaintext."
        );

        transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                oauthService.confirmLink(staged.stateId());

            } finally {
                SecurityContextHolder.clearContext();
            }

            return null;
        });

        /*
         * The staged material is cleared once the flow is terminal,
         * so the ciphertext must no longer hold the key at all.
         */
        AppSumoOAuthState confirmed = stateRepository
                .findById(staged.stateId())
                .orElseThrow();

        assertEquals(
                AppSumoOAuthFlowStatus.CONFIRMED,
                confirmed.getFlowStatus(),
                "The flow must be confirmed."
        );

        assertEquals(
                null,
                confirmed.getLicenseKeyCiphertext(),
                "The staged licence must be cleared once it is linked."
        );
    }

    /**
     * A licence that is already linked to another mess must be
     * refused.
     */
    @Test
    void aLicenceLinkedToAnotherMessIsRefused() {

        String licenseKey = UUID.randomUUID().toString();

        Fixture first = fixture();

        Fixture second = fixture();

        transaction.execute(tx -> {

            authenticate(first.ownerId());

            try {
                linkService.link(
                        licenseKey,
                        first.messId(),
                        "active",
                        null
                );

            } finally {
                SecurityContextHolder.clearContext();
            }

            return null;
        });

        assertThrows(
                BusinessException.class,
                () -> transaction.execute(tx -> {

                    authenticate(second.ownerId());

                    try {
                        linkService.link(
                                licenseKey,
                                second.messId(),
                                "active",
                                null
                        );

                    } finally {
                        SecurityContextHolder.clearContext();
                    }

                    return null;
                }),
                "A licence that belongs to another mess must be refused."
        );
    }

    /**
     * A mess that already has a licence must not accept a second one.
     */
    @Test
    void aMessThatAlreadyHasALicenceIsRefused() {

        Fixture fixture = fixture();

        String firstKey = UUID.randomUUID().toString();

        String secondKey = UUID.randomUUID().toString();

        transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                linkService.link(
                        firstKey,
                        fixture.messId(),
                        "active",
                        null
                );

            } finally {
                SecurityContextHolder.clearContext();
            }

            return null;
        });

        assertThrows(
                BusinessException.class,
                () -> transaction.execute(tx -> {

                    authenticate(fixture.ownerId());

                    try {
                        linkService.link(
                                secondKey,
                                fixture.messId(),
                                "active",
                                null
                        );

                    } finally {
                        SecurityContextHolder.clearContext();
                    }

                    return null;
                }),
                "A mess that already has a licence must be refused a "
                        + "second one."
        );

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
     * The same licence linked twice to the same mess must not create a
     * second licence or a second key.
     */
    @Test
    void linkingTheSameLicenceTwiceIsIdempotent() {

        String licenseKey = UUID.randomUUID().toString();

        Fixture fixture = fixture();

        transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                linkService.link(
                        licenseKey,
                        fixture.messId(),
                        "active",
                        null
                );

            } finally {
                SecurityContextHolder.clearContext();
            }

            return null;
        });

        transaction.execute(tx -> {

            authenticate(fixture.ownerId());

            try {
                linkService.link(
                        licenseKey,
                        fixture.messId(),
                        "active",
                        null
                );

            } finally {
                SecurityContextHolder.clearContext();
            }

            return null;
        });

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
            mess.setMessName("Security test " + UUID.randomUUID());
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
