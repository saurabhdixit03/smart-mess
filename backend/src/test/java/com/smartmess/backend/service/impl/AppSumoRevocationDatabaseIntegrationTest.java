package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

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
import com.smartmess.backend.entity.Customer;
import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.entity.MessOwner;
import com.smartmess.backend.enums.LicenseKeyStatus;
import com.smartmess.backend.enums.LicenseProvider;
import com.smartmess.backend.enums.LicenseStatus;
import com.smartmess.backend.enums.MessOwnerStatus;
import com.smartmess.backend.repository.AppSumoLicenseKeyRepository;
import com.smartmess.backend.repository.CustomerRepository;
import com.smartmess.backend.repository.MessLicenseRepository;
import com.smartmess.backend.repository.MessOwnerRepository;
import com.smartmess.backend.repository.MessRepository;
import com.smartmess.backend.service.AppSumoLicenseKeyCipher;
import com.smartmess.backend.service.AppSumoWebhookService;

import jakarta.persistence.EntityManager;

/**
 * Integration coverage for the revocation of a deactivated AppSumo
 * licence against a real MySQL database.
 *
 * <p>These cases depend on real database behaviour and cannot be
 * proven with mocks: that the owner row is written and committed, that
 * the customer data survives the suspension, and that a reactivation
 * restores the owner.
 *
 * <p>The test owns a dedicated scratch database and never touches
 * smart_mess, smart_mess_worker_test or any production database.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/smart_mess_appsumo_revocation_test",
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
class AppSumoRevocationDatabaseIntegrationTest {

    private static final String TEST_DATABASE =
            "smart_mess_appsumo_revocation_test";

    private static final String TEST_DATABASE_URL =
            "jdbc:mysql://localhost:3306/" + TEST_DATABASE;

    private static final String PRIVATE_KEY =
            "integration-test-private-key";

    private static final Instant NOW =
            Instant.parse("2026-12-14T10:00:00Z");

    @Autowired
    private AppSumoWebhookService webhookService;

    @Autowired
    private AppSumoLicenseKeyRepository keyRepository;

    @Autowired
    private MessLicenseRepository licenseRepository;

    @Autowired
    private MessOwnerRepository messOwnerRepository;

    @Autowired
    private MessRepository messRepository;

    @Autowired
    private CustomerRepository customerRepository;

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
                        "The revocation integration test requires the "
                                + "exact " + TEST_DATABASE + " database."
                );
            }
        }
    }

    @TestConfiguration
    static class FixedClockConfiguration {

        @Bean
        @Primary
        Clock revocationIntegrationClock() {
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
     * A deactivation suspends the owner of the mess.
     */
    @Test
    void aDeactivationSuspendsTheOwner() {

        String licenseKey = UUID.randomUUID().toString();

        Fixture fixture = fixture(licenseKey);

        assertEquals(
                MessOwnerStatus.ACTIVE,
                owner(fixture).getStatus(),
                "The owner must start active."
        );

        deliver(deactivateBody(licenseKey, 2000L));

        assertEquals(
                MessOwnerStatus.SUSPENDED,
                owner(fixture).getStatus(),
                "A refunded licence must suspend the owner."
        );
    }

    /**
     * A reactivation restores the owner.
     */
    @Test
    void aReactivationRestoresTheOwner() {

        String licenseKey = UUID.randomUUID().toString();

        Fixture fixture = fixture(licenseKey);

        deliver(deactivateBody(licenseKey, 2000L));

        assertEquals(
                MessOwnerStatus.SUSPENDED,
                owner(fixture).getStatus(),
                "The owner must be suspended after the deactivation."
        );

        deliver(activateBody(licenseKey, 3000L));

        assertEquals(
                MessOwnerStatus.ACTIVE,
                owner(fixture).getStatus(),
                "A reactivated licence must restore the owner."
        );
    }

    /**
     * The customer data of a revoked mess survives the suspension.
     */
    @Test
    void theCustomerDataSurvivesARefund() {

        String licenseKey = UUID.randomUUID().toString();

        Fixture fixture = fixture(licenseKey);

        Long customerId = transaction.execute(tx -> {

            Customer customer = new Customer();
            customer.setFullName("A customer");
            customer.setMess(
                    messRepository.findById(fixture.messId())
                            .orElseThrow()
            );
            customer.setJoiningDate(java.time.LocalDate.now());
            customer.setEmail("customer-" + UUID.randomUUID()
                    + "@example.com");
            customer.setMobileNumber(
                    "9" + UUID.randomUUID().toString()
                            .replace("-", "")
                            .substring(0, 9)
            );
            customer.setPassword("a-password");
            customer.setStatus(
                    com.smartmess.backend.enums.CustomerStatus.ACTIVE
            );

            entityManager.persist(customer);
            entityManager.flush();

            return customer.getCustomerId();
        });

        deliver(deactivateBody(licenseKey, 2000L));

        assertEquals(
                MessOwnerStatus.SUSPENDED,
                owner(fixture).getStatus(),
                "The owner must be suspended."
        );

        assertTrue(
                customerRepository.findById(customerId).isPresent(),
                "The customer data must survive the suspension. A refund "
                        + "must not delete anything."
        );

        assertEquals(
                1,
                customerRepository.countByMess_MessId(fixture.messId()),
                "The customer count must survive the suspension."
        );

        deliver(activateBody(licenseKey, 3000L));

        assertEquals(
                MessOwnerStatus.ACTIVE,
                owner(fixture).getStatus(),
                "The owner must be restored."
        );

        assertTrue(
                customerRepository.findById(customerId).isPresent(),
                "The customer data must survive the reactivation too."
        );
    }

    /**
     * The licence and the key follow the event, and the owner follows
     * the licence.
     */
    @Test
    void theLicenceKeyAndOwnerAgreeAfterAnEvent() {

        String licenseKey = UUID.randomUUID().toString();

        Fixture fixture = fixture(licenseKey);

        deliver(activateBody(licenseKey, 2000L));

        assertEquals(
                LicenseStatus.ACTIVE,
                license(fixture).getLicenseStatus(),
                "The licence must be active."
        );

        assertEquals(
                LicenseKeyStatus.ACTIVE,
                key(fixture).getKeyStatus(),
                "The key must be active."
        );

        assertEquals(
                MessOwnerStatus.ACTIVE,
                owner(fixture).getStatus(),
                "The owner must stay active."
        );

        deliver(deactivateBody(licenseKey, 3000L));

        assertEquals(
                LicenseStatus.DEACTIVATED,
                license(fixture).getLicenseStatus(),
                "The licence must be deactivated."
        );

        assertEquals(
                LicenseKeyStatus.DEACTIVATED,
                key(fixture).getKeyStatus(),
                "The key must be deactivated."
        );

        assertEquals(
                MessOwnerStatus.SUSPENDED,
                owner(fixture).getStatus(),
                "The owner must be suspended."
        );
    }

    /**
     * A repeated deactivation does not change anything.
     */
    @Test
    void aRepeatedDeactivationIsIdempotent() {

        String licenseKey = UUID.randomUUID().toString();

        Fixture fixture = fixture(licenseKey);

        deliver(deactivateBody(licenseKey, 2000L));

        deliver(deactivateBody(licenseKey, 2000L));

        assertEquals(
                MessOwnerStatus.SUSPENDED,
                owner(fixture).getStatus(),
                "The owner must stay suspended after a repeated event."
        );
    }

    /**
     * A reactivation does not enable an owner that was disabled
     * administratively.
     *
     * <p>The two suspensions have to stay apart. A person disabled the
     * account, so only a person may enable it again. A licence
     * reactivation must not silently undo that.
     */
    @Test
    void aReactivationDoesNotEnableAnAdministrativelyDisabledOwner() {

        String licenseKey = UUID.randomUUID().toString();

        Fixture fixture = fixture(licenseKey);

        disableAdministratively(fixture);

        assertEquals(
                MessOwnerStatus.INACTIVE,
                owner(fixture).getStatus(),
                "The owner must start out disabled by a person."
        );

        deliver(deactivateBody(licenseKey, 2000L));

        assertEquals(
                MessOwnerStatus.INACTIVE,
                owner(fixture).getStatus(),
                "The licence must not overwrite an administrative "
                        + "suspension."
        );

        deliver(activateBody(licenseKey, 3000L));

        assertEquals(
                MessOwnerStatus.INACTIVE,
                owner(fixture).getStatus(),
                "A reactivation must not enable an owner that a person "
                        + "disabled. Only a person may undo that."
        );
    }

    /**
     * A deactivation for a key that an upgrade already replaced does
     * not suspend the owner.
     *
     * <p>The replacement key is still active, so the mess is still
     * entitled to use the application.
     */
    @Test
    void aDeactivationOfAReplacedKeyDoesNotSuspendTheOwner() {

        String licenseKey = UUID.randomUUID().toString();

        Fixture fixture = fixture(licenseKey);

        deliver(upgradeBody(
                licenseKey,
                UUID.randomUUID().toString(),
                2000L
        ));

        assertEquals(
                MessOwnerStatus.ACTIVE,
                owner(fixture).getStatus(),
                "The owner must stay active after an upgrade."
        );

        deliver(deactivateBody(licenseKey, 3000L));

        assertEquals(
                MessOwnerStatus.ACTIVE,
                owner(fixture).getStatus(),
                "A deactivate for a key that was replaced must not "
                        + "suspend the owner. The replacement key is "
                        + "still active."
        );
    }

    /**
     * Disables the owner the way a person would, not the way the
     * licence does.
     */
    private void disableAdministratively(Fixture fixture) {

        transaction.execute(tx -> {

            MessOwner messOwner = entityManager.find(
                    MessOwner.class,
                    fixture.ownerId(),
                    jakarta.persistence.LockModeType.PESSIMISTIC_WRITE
            );

            messOwner.setStatus(MessOwnerStatus.INACTIVE);

            entityManager.flush();

            return null;
        });
    }

    private MessOwner owner(Fixture fixture) {

        return messOwnerRepository
                .findByMess_MessId(fixture.messId())
                .orElseThrow();
    }

    private MessLicense license(Fixture fixture) {

        return licenseRepository.findById(fixture.licenseId())
                .orElseThrow();
    }

    private AppSumoLicenseKey key(Fixture fixture) {

        return keyRepository.findById(fixture.keyId())
                .orElseThrow();
    }

    /**
     * A mess with an owner, a licence and a linked key.
     */
    private record Fixture(
            Long messId,
            Long licenseId,
            Long keyId,
            Long ownerId
    ) {
    }

    private Fixture fixture(String licenseKey) {

        return transaction.execute(tx -> {

            Mess mess = new Mess();
            mess.setMessName("Revocation test " + UUID.randomUUID());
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
            owner.setStatus(MessOwnerStatus.ACTIVE);

            entityManager.persist(owner);

            MessLicense license = new MessLicense();
            license.setMess(mess);
            license.setProvider(LicenseProvider.APPSUMO);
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
                    key.getAppSumoLicenseKeyId(),
                    owner.getMessOwnerId()
            );
        });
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

    private String upgradeBody(
            String licenseKey,
            String newLicenseKey,
            long createdAt) {

        return """
                {
                  "license_key": "%s",
                  "prev_license_key": "%s",
                  "event": "upgrade",
                  "license_status": "inactive",
                  "tier": 2,
                  "event_timestamp": %d,
                  "created_at": %d
                }
                """.formatted(
                        newLicenseKey,
                        licenseKey,
                        createdAt,
                        createdAt
                );
    }
}
