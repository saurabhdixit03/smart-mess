package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.smartmess.backend.dto.request.CustomerRegistrationRequest;
import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.entity.MessOwner;
import com.smartmess.backend.enums.LicenseProvider;
import com.smartmess.backend.enums.LicenseStatus;
import com.smartmess.backend.enums.MessOwnerStatus;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.repository.CustomerRepository;
import com.smartmess.backend.repository.MessLicenseRepository;
import com.smartmess.backend.repository.MessRepository;
import com.smartmess.backend.service.AuthService;

import jakarta.persistence.EntityManager;

/**
 * Integration coverage for the customer limit of a licence tier
 * against a real MySQL database.
 *
 * <p>The limit is checked in the same transaction as the registration,
 * so the count that is checked and the customer that is created are
 * the same transaction. A mock cannot prove that.
 *
 * <p>The test owns a dedicated scratch database and never touches
 * smart_mess, smart_mess_worker_test or any production database.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/smart_mess_appsumo_customer_limit_test",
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
        "app.mail.brevo.api-key=unused-in-integration-tests",
        "app.licensing.tier1.max-customers=2"
})
class AppSumoCustomerLimitDatabaseIntegrationTest {

    private static final String TEST_DATABASE =
            "smart_mess_appsumo_customer_limit_test";

    private static final String TEST_DATABASE_URL =
            "jdbc:mysql://localhost:3306/" + TEST_DATABASE;

    private static final Instant NOW =
            Instant.parse("2026-12-14T10:00:00Z");

    @Autowired
    private AuthService authService;

    @Autowired
    private MessRepository messRepository;

    @Autowired
    private MessLicenseRepository licenseRepository;

    @Autowired
    private CustomerRepository customerRepository;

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
                        "The customer limit integration test requires "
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
        Clock customerLimitIntegrationClock() {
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
     * A mess whose licence tier allows two customers may register two
     * and not a third.
     */
    @Test
    void theCustomerLimitOfTheTierIsEnforced() {

        String registrationCode = registrationCode();

        withLicence(registrationCode, "TIER_1");

        register(registrationCode, 1);
        register(registrationCode, 2);

        assertEquals(
                2,
                customerRepository.countByMess_MessId(messIdOf(
                        registrationCode)),
                "The two customers must have been created."
        );

        assertThrows(
                BusinessException.class,
                () -> register(registrationCode, 3),
                "The third customer must be refused, because the tier "
                        + "allows two."
        );

        assertEquals(
                2,
                customerRepository.countByMess_MessId(messIdOf(
                        registrationCode)),
                "The refused registration must not create a customer."
        );
    }

    /**
     * A mess without a licence is not limited, so that enabling the
     * integration may not take anything away from a mess that already
     * had customers.
     */
    @Test
    void aMessWithoutALicenceIsNotLimited() {

        String registrationCode = registrationCode();

        withMess(registrationCode);

        register(registrationCode, 1);
        register(registrationCode, 2);
        register(registrationCode, 3);

        assertEquals(
                3,
                customerRepository.countByMess_MessId(messIdOf(
                        registrationCode)),
                "A mess without a licence must not lose the customers it "
                        + "already has."
        );
    }

    /**
     * A deactivated licence does not grant the tier, so the limit of
     * the tier does not apply to a refunded mess.
     */
    @Test
    void aDeactivatedLicenceDoesNotApplyTheLimit() {

        String registrationCode = registrationCode();

        withLicence(registrationCode, "TIER_1");

        deactivateLicence(registrationCode);

        register(registrationCode, 1);
        register(registrationCode, 2);
        register(registrationCode, 3);

        assertEquals(
                3,
                customerRepository.countByMess_MessId(messIdOf(
                        registrationCode)),
                "A deactivated licence grants nothing, so the limit of "
                        + "the tier does not apply."
        );
    }

    private void register(String registrationCode, int index) {

        authService.registerCustomer(
                new CustomerRegistrationRequest(
                        "A customer " + index,
                        mobileNumber(),
                        "customer-" + UUID.randomUUID() + "@example.com",
                        "a-password",
                        registrationCode
                )
        );
    }

    /**
     * A mobile number that is globally unique.
     *
     * <p>The mobile number of a customer is unique across the whole
     * schema, so every registration needs its own.
     */
    private String mobileNumber() {

        return "9" + UUID.randomUUID().toString()
                .replace("-", "")
                .substring(0, 9);
    }

    /**
     * Creates a mess with an owner and an active licence of a tier.
     */
    private void withLicence(
            String registrationCode,
            String tierCode) {

        transaction.execute(tx -> {

            Mess mess = new Mess();
            mess.setMessName("Customer limit test");
            mess.setRegistrationCode(registrationCode);

            entityManager.persist(mess);

            MessOwner owner = new MessOwner();
            owner.setFullName("An owner");
            owner.setMess(mess);
            owner.setMobileNumber(
                    "8" + UUID.randomUUID().toString()
                            .replace("-", "")
                            .substring(0, 9)
            );
            owner.setEmail("owner-" + UUID.randomUUID() + "@example.com");
            owner.setPassword("a-password");
            owner.setStatus(MessOwnerStatus.ACTIVE);

            entityManager.persist(owner);

            MessLicense license = new MessLicense();
            license.setMess(mess);
            license.setProvider(LicenseProvider.APPSUMO);
            license.setLicenseStatus(LicenseStatus.ACTIVE);
            license.setTierCode(tierCode);

            entityManager.persist(license);

            entityManager.flush();

            return null;
        });
    }

    /**
     * Creates a mess with an owner and no licence.
     */
    private void withMess(String registrationCode) {

        transaction.execute(tx -> {

            Mess mess = new Mess();
            mess.setMessName("Customer limit test");
            mess.setRegistrationCode(registrationCode);

            entityManager.persist(mess);

            MessOwner owner = new MessOwner();
            owner.setFullName("An owner");
            owner.setMess(mess);
            owner.setMobileNumber(
                    "8" + UUID.randomUUID().toString()
                            .replace("-", "")
                            .substring(0, 9)
            );
            owner.setEmail("owner-" + UUID.randomUUID() + "@example.com");
            owner.setPassword("a-password");
            owner.setStatus(MessOwnerStatus.ACTIVE);

            entityManager.persist(owner);

            entityManager.flush();

            return null;
        });
    }

    /**
     * Deactivates the licence of a mess.
     */
    private void deactivateLicence(String registrationCode) {

        transaction.execute(tx -> {

            Mess mess = messRepository
                    .findByRegistrationCode(registrationCode)
                    .orElseThrow();

            MessLicense license = licenseRepository
                    .findByMess_MessId(mess.getMessId())
                    .orElseThrow();

            license.setLicenseStatus(LicenseStatus.DEACTIVATED);

            licenseRepository.save(license);

            return null;
        });
    }

    private Long messIdOf(String registrationCode) {

        return messRepository
                .findByRegistrationCode(registrationCode)
                .orElseThrow()
                .getMessId();
    }

    private String registrationCode() {

        return UUID.randomUUID().toString();
    }
}
