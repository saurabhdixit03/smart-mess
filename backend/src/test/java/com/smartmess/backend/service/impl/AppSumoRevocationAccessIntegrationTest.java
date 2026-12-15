package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.smartmess.backend.config.WebSocketAuthInterceptor;
import com.smartmess.backend.dto.request.OwnerLoginRequest;
import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.entity.MessOwner;
import com.smartmess.backend.enums.MessOwnerStatus;
import com.smartmess.backend.enums.UserRole;
import com.smartmess.backend.security.CustomUserDetailsService;
import com.smartmess.backend.security.JwtService;
import com.smartmess.backend.service.AuthService;

import jakarta.persistence.EntityManager;

/**
 * Integration coverage of the access of a revoked owner.
 *
 * <p>A revoked licence suspends the owner, and the suspension has to
 * reach all three authentication paths: the login, an existing token
 * and a WebSocket connection. All three resolve the account from the
 * database, so a suspended owner is refused by all three.
 *
 * <p>The test owns a dedicated scratch database and never touches
 * smart_mess, smart_mess_worker_test or any production database.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/smart_mess_appsumo_revocation_access_test",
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
class AppSumoRevocationAccessIntegrationTest {

    private static final String TEST_DATABASE =
            "smart_mess_appsumo_revocation_access_test";

    private static final String TEST_DATABASE_URL =
            "jdbc:mysql://localhost:3306/" + TEST_DATABASE;

    private static final Instant NOW =
            Instant.parse("2026-12-14T10:00:00Z");

    @Autowired
    private AuthService authService;

    @Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private CustomUserDetailsService userDetailsService;

    @Autowired
    private WebSocketAuthInterceptor webSocketAuthInterceptor;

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
                        "The revocation access integration test requires "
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
        Clock revocationAccessIntegrationClock() {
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
     * An active owner can log in and can use an existing token.
     */
    @Test
    void anActiveOwnerCanLogInAndUseAToken() {

        Owner owner = owner(MessOwnerStatus.ACTIVE);

        assertNotNull(
                login(owner),
                "An active owner must be able to log in."
        );

        String token = jwtService.generateToken(
                owner.email(),
                UserRole.OWNER
        );

        assertNotNull(
                userDetailsService.loadUserByEmail(
                        owner.email(),
                        UserRole.OWNER
                ),
                "An active owner must be able to use an existing token."
        );

        assertNotNull(
                connect(token),
                "An active owner must be able to open a WebSocket."
        );
    }

    /**
     * A suspended owner cannot log in, cannot use an existing token
     * and cannot open a WebSocket.
     *
     * <p>The token was issued before the suspension. It is still
     * cryptographically valid, but every authentication path resolves
     * the account from the database, so the suspension reaches it.
     */
    @Test
    void aSuspendedOwnerIsRefusedEverywhere() {

        Owner owner = owner(MessOwnerStatus.SUSPENDED);

        assertThrows(
                Exception.class,
                () -> login(owner),
                "A suspended owner must not be able to log in."
        );

        String token = jwtService.generateToken(
                owner.email(),
                UserRole.OWNER
        );

        assertNotNull(
                token,
                "A token is still issued, so that the refusal is "
                        + "proved to come from the account status and not "
                        + "from the token."
        );

        assertThrows(
                UsernameNotFoundException.class,
                () -> userDetailsService.loadUserByEmail(
                        owner.email(),
                        UserRole.OWNER
                ),
                "A suspended owner must not be able to use an existing "
                        + "token."
        );

        assertThrows(
                UsernameNotFoundException.class,
                () -> connect(token),
                "A suspended owner must not be able to open a WebSocket."
        );
    }

    /**
     * The suspension is effective immediately, without a token
     * expiring and without a new login.
     */
    @Test
    void aSuspensionTakesEffectImmediately() {

        Owner owner = owner(MessOwnerStatus.ACTIVE);

        String token = jwtService.generateToken(
                owner.email(),
                UserRole.OWNER
        );

        assertNotNull(
                userDetailsService.loadUserByEmail(
                        owner.email(),
                        UserRole.OWNER
                ),
                "The owner must start out able to authenticate."
        );

        suspend(owner);

        assertThrows(
                UsernameNotFoundException.class,
                () -> userDetailsService.loadUserByEmail(
                        owner.email(),
                        UserRole.OWNER
                ),
                "The token must stop working as soon as the owner is "
                        + "suspended, not when it expires."
        );
    }

    /**
     * Logs the owner in.
     */
    private Object login(Owner owner) {

        try {
            return authService.loginOwner(
                    new OwnerLoginRequest(
                            owner.email(),
                            owner.password()
                    )
            );

        } catch (RuntimeException exception) {
            throw new IllegalStateException(
                    "The login failed for " + owner.email() + ": "
                            + exception.getMessage(),
                    exception
            );
        }
    }

    /**
     * Opens a WebSocket connection with the token.
     */
    private Object connect(String token) {

        StompHeaderAccessor accessor = StompHeaderAccessor.create(
                StompCommand.CONNECT
        );

        accessor.setNativeHeader(
                "Authorization",
                "Bearer " + token
        );

        accessor.setLeaveMutable(true);

        Message<?> message =
                org.springframework.messaging.support
                        .MessageBuilder.createMessage(
                                new byte[0],
                                accessor.getMessageHeaders()
                        );

        webSocketAuthInterceptor.preSend(
                message,
                null
        );

        return accessor.getUser();
    }

    /**
     * Suspends the owner.
     */
    private void suspend(Owner owner) {

        transaction.execute(tx -> {

            MessOwner messOwner = entityManager.find(
                    MessOwner.class,
                    owner.id(),
                    jakarta.persistence.LockModeType.PESSIMISTIC_WRITE
            );

            messOwner.setStatus(MessOwnerStatus.SUSPENDED);

            entityManager.flush();

            return null;
        });
    }

    /**
     * An owner of a mess.
     */
    private record Owner(
            Long id,
            String email,
            String password
    ) {
    }

    /*
     * The plaintext password of every owner of this test. It is
     * always the same, because the owner record carries the plaintext
     * and the encoded form is only used when the owner is written.
     */
    private static final String PASSWORD = "a-password";

    private Owner owner(MessOwnerStatus status) {

        String email = "owner-" + UUID.randomUUID() + "@example.com";

        String password = PASSWORD;

        Long id = transaction.execute(tx -> {

            Mess mess = new Mess();
            mess.setMessName("Revocation access test");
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
            owner.setEmail(email);
            owner.setPassword(passwordEncoder.encode(password));
            owner.setStatus(status);

            entityManager.persist(owner);
            entityManager.flush();

            return owner.getMessOwnerId();
        });

        return new Owner(id, email, password);
    }
}
