package com.smartmess.backend;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.smartmess.backend.service.EmailService;
import com.smartmess.backend.service.impl.EmailServiceImpl;

/**
 * Regression test proving the application starts without Brevo
 * credentials.
 *
 * <p>Email delivery is an optional capability. A missing
 * {@code BREVO_API_KEY} must not stop the application from starting.
 *
 * <p>This test deliberately does <strong>not</strong> mock
 * {@link EmailService}. Mocking it would replace the real bean and
 * would hide the very failure this test exists to prevent.
 */
@SpringBootTest(properties = {
        "app.seed-demo-data=false",
        "app.billing.automation.enabled=false",
        "app.mail.notifications.enabled=false",
        "app.cashfree.enabled=false",
        "spring.flyway.enabled=false",

        /*
         * No Brevo API key is configured. The placeholder must resolve
         * to an empty value rather than failing to resolve.
         */
        "app.mail.brevo.api-key="
})
class BackendApplicationWithoutBrevoTests {

    @Autowired
    private EmailService emailService;

    @Test
    @DisplayName("the context loads without a Brevo API key")
    void contextLoadsWithoutBrevoApiKey() {
        assertNotNull(
                emailService,
                "The email service must still be injectable."
        );
    }

    @Test
    @DisplayName("the real email service bean is created")
    void realEmailServiceBeanIsCreated() {

        assertInstanceOf(
                EmailServiceImpl.class,
                emailService,
                "The real implementation must be in use, "
                        + "not a mock."
        );
    }
}
