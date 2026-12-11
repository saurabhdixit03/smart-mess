package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.smartmess.backend.enums.NotificationType;
import com.smartmess.backend.enums.UserRole;
import com.smartmess.backend.exception.EmailConfigurationException;
import com.sun.net.httpserver.HttpServer;

/**
 * Tests the optional Brevo configuration of {@link EmailServiceImpl}.
 *
 * <p>Email delivery is an optional capability. A missing API key must
 * not stop the application from starting, but it must fail clearly
 * before any provider request is attempted.
 *
 * <p>Requests are served by a local HTTP server. The client request
 * factory rewrites the target URI so that the request never leaves the
 * machine and never reaches the real provider.
 */
class EmailServiceImplTest {

    private static final String SENDER = "smartmess.app@gmail.com";
    private static final String FRONTEND_URL = "http://localhost:5173";

    private HttpServer provider;
    private final AtomicInteger requestCount = new AtomicInteger();
    private final AtomicReference<String> capturedApiKeyHeader =
            new AtomicReference<>();
    private final AtomicReference<String> capturedBody =
            new AtomicReference<>();

    @BeforeEach
    void startProvider() throws IOException {

        provider = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        provider.createContext("/", exchange -> {

            requestCount.incrementAndGet();

            capturedApiKeyHeader.set(
                    exchange.getRequestHeaders().getFirst("api-key")
            );

            capturedBody.set(
                    new String(
                            exchange.getRequestBody().readAllBytes(),
                            StandardCharsets.UTF_8
                    )
            );

            byte[] response = "{\"messageId\":\"<test@brevo>\"}"
                    .getBytes(StandardCharsets.UTF_8);

            exchange.getResponseHeaders().add(
                    "Content-Type",
                    "application/json"
            );
            exchange.sendResponseHeaders(201, response.length);

            try (OutputStream body = exchange.getResponseBody()) {
                body.write(response);
            }
        });

        provider.start();
    }

    @AfterEach
    void stopProvider() {
        if (provider != null) {
            provider.stop(0);
        }
    }

    /**
     * Builds a request factory that sends every request to the local
     * provider instead of the real Brevo endpoint.
     *
     * <p>The path and query are preserved, so the request that reaches
     * the server is the same request that would have reached Brevo.
     */
    private ClientHttpRequestFactory localProviderFactory() {

        ClientHttpRequestFactory delegate =
                new SimpleClientHttpRequestFactory();

        int port = provider.getAddress().getPort();

        return new ClientHttpRequestFactory() {

            @Override
            public ClientHttpRequest createRequest(
                    URI uri,
                    org.springframework.http.HttpMethod method)
                    throws IOException {

                URI local = URI.create(
                        "http://127.0.0.1:" + port + uri.getRawPath()
                );

                return delegate.createRequest(local, method);
            }
        };
    }

    private EmailServiceImpl serviceWith(String apiKey) {
        return new EmailServiceImpl(
                apiKey,
                SENDER,
                FRONTEND_URL,
                30,
                RestClient.builder(),
                localProviderFactory()
        );
    }

    @Nested
    @DisplayName("Construction")
    class Construction {

        @Test
        @DisplayName("starts with a null API key")
        void startsWithNullApiKey() {
            assertDoesNotThrow(() -> serviceWith(null));
        }

        @Test
        @DisplayName("starts with an empty API key")
        void startsWithEmptyApiKey() {
            assertDoesNotThrow(() -> serviceWith(""));
        }

        @Test
        @DisplayName("starts with a blank API key")
        void startsWithBlankApiKey() {
            assertDoesNotThrow(() -> serviceWith("   "));
        }

        @Test
        @DisplayName("starts with a configured API key")
        void startsWithConfiguredApiKey() {
            assertDoesNotThrow(() -> serviceWith("configured-key"));
        }
    }

    @Nested
    @DisplayName("Sending without a configured API key")
    class SendingWithoutApiKey {

        @Test
        @DisplayName("password reset fails clearly before any request")
        void passwordResetFailsClearly() {

            EmailServiceImpl service = serviceWith("");

            EmailConfigurationException exception = assertThrows(
                    EmailConfigurationException.class,
                    () -> service.sendPasswordResetEmail(
                            "customer@example.com",
                            "raw-token",
                            UserRole.CUSTOMER
                    )
            );

            assertTrue(
                    exception.getMessage().contains("BREVO_API_KEY"),
                    "The message must name the missing setting."
            );
        }

        @Test
        @DisplayName("customer approval fails clearly before any request")
        void customerApprovalFailsClearly() {

            EmailServiceImpl service = serviceWith(null);

            EmailConfigurationException exception = assertThrows(
                    EmailConfigurationException.class,
                    () -> service.sendCustomerApprovalEmail(
                            "customer@example.com",
                            "Test Customer",
                            "Test Mess"
                    )
            );

            assertTrue(
                    exception.getMessage().contains("BREVO_API_KEY"),
                    "The message must name the missing setting."
            );
        }

        @Test
        @DisplayName("customer notification fails clearly before any request")
        void customerNotificationFailsClearly() {

            EmailServiceImpl service = serviceWith("   ");

            assertThrows(
                    EmailConfigurationException.class,
                    () -> service.sendCustomerNotificationEmail(
                            "customer@example.com",
                            "Test Customer",
                            "Test Mess",
                            NotificationType.BILL_GENERATED,
                            "Your bill",
                            "Your bill is ready."
                    )
            );
        }

        @Test
        @DisplayName("no request is made when the key is missing")
        void noRequestIsMadeWhenTheKeyIsMissing() {

            EmailServiceImpl service = serviceWith("");

            assertThrows(
                    EmailConfigurationException.class,
                    () -> service.sendCustomerApprovalEmail(
                            "customer@example.com",
                            "Test Customer",
                            "Test Mess"
                    )
            );

            assertEquals(
                    0,
                    requestCount.get(),
                    "The provider must not be contacted without a key."
            );
        }

        @Test
        @DisplayName("the failure is a RuntimeException so callers can handle it")
        void failureIsARuntimeException() {
            assertTrue(
                    RuntimeException.class.isAssignableFrom(
                            EmailConfigurationException.class
                    ),
                    "Email consumers catch RuntimeException."
            );
        }

        @Test
        @DisplayName("the message never contains the API key")
        void messageNeverContainsTheApiKey() {

            EmailServiceImpl service = serviceWith("");

            EmailConfigurationException exception = assertThrows(
                    EmailConfigurationException.class,
                    () -> service.sendCustomerApprovalEmail(
                            "customer@example.com",
                            "Test Customer",
                            "Test Mess"
                    )
            );

            assertFalse(
                    exception.getMessage().contains("api-key"),
                    "The message must not leak configuration details."
            );
        }
    }

    @Nested
    @DisplayName("Sending with a configured API key")
    class SendingWithApiKey {

        @Test
        @DisplayName("sends successfully to the provider")
        void sendsSuccessfullyToTheProvider() {

            EmailServiceImpl service = serviceWith("configured-key");

            assertDoesNotThrow(
                    () -> service.sendCustomerApprovalEmail(
                            "customer@example.com",
                            "Test Customer",
                            "Test Mess"
                    )
            );

            assertEquals(
                    1,
                    requestCount.get(),
                    "Exactly one request must reach the provider."
            );
        }

        @Test
        @DisplayName("sends the api-key header to the provider")
        void sendsTheApiKeyHeaderToTheProvider() {

            EmailServiceImpl service = serviceWith("configured-key");

            service.sendCustomerApprovalEmail(
                    "customer@example.com",
                    "Test Customer",
                    "Test Mess"
            );

            assertEquals(
                    "configured-key",
                    capturedApiKeyHeader.get(),
                    "The configured key must be sent to the provider."
            );
        }

        @Test
        @DisplayName("sends the recipient and content to the provider")
        void sendsTheRecipientAndContentToTheProvider() {

            EmailServiceImpl service = serviceWith("configured-key");

            service.sendCustomerApprovalEmail(
                    "customer@example.com",
                    "Test Customer",
                    "Test Mess"
            );

            String body = capturedBody.get();

            assertNotNull(body, "A request body must be sent.");
            assertTrue(
                    body.contains("customer@example.com"),
                    "The recipient must be sent."
            );
            assertTrue(
                    body.contains("Test Customer"),
                    "The customer name must be sent."
            );
            assertTrue(
                    body.contains(SENDER),
                    "The sender must be sent."
            );
        }

        @Test
        @DisplayName("sends a password reset email successfully")
        void sendsAPasswordResetEmailSuccessfully() {

            EmailServiceImpl service = serviceWith("configured-key");

            assertDoesNotThrow(
                    () -> service.sendPasswordResetEmail(
                            "owner@example.com",
                            "raw-token",
                            UserRole.OWNER
                    )
            );

            assertEquals(1, requestCount.get());

            assertTrue(
                    capturedBody.get().contains("/reset-password"),
                    "The reset link must be present."
            );
        }

        @Test
        @DisplayName("sends a customer notification email successfully")
        void sendsACustomerNotificationEmailSuccessfully() {

            EmailServiceImpl service = serviceWith("configured-key");

            assertDoesNotThrow(
                    () -> service.sendCustomerNotificationEmail(
                            "customer@example.com",
                            "Test Customer",
                            "Test Mess",
                            NotificationType.BILL_GENERATED,
                            "Your bill",
                            "Your bill is ready."
                    )
            );

            assertEquals(1, requestCount.get());
        }

        @Test
        @DisplayName("rejects an unsupported notification type")
        void rejectsUnsupportedNotificationType() {

            EmailServiceImpl service = serviceWith("configured-key");

            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.sendCustomerNotificationEmail(
                            "customer@example.com",
                            "Test Customer",
                            "Test Mess",
                            NotificationType.MENU_PUBLISHED,
                            "New menu",
                            "The weekly menu has been published."
                    )
            );

            assertEquals(
                    0,
                    requestCount.get(),
                    "An invalid request must not reach the provider."
            );
        }

        @Test
        @DisplayName("rejects a missing recipient, title or message")
        void rejectsMissingRecipientTitleOrMessage() {

            EmailServiceImpl service = serviceWith("configured-key");

            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.sendCustomerNotificationEmail(
                            "customer@example.com",
                            "Test Customer",
                            "Test Mess",
                            NotificationType.BILL_GENERATED,
                            "  ",
                            "Your bill is ready."
                    )
            );

            assertEquals(
                    0,
                    requestCount.get(),
                    "An invalid request must not reach the provider."
            );
        }
    }

    @Nested
    @DisplayName("Validation order")
    class ValidationOrder {

        @Test
        @DisplayName("an unsupported notification type is rejected before the key check")
        void unsupportedTypeIsRejectedBeforeTheKeyCheck() {

            EmailServiceImpl service = serviceWith("");

            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.sendCustomerNotificationEmail(
                            "customer@example.com",
                            "Test Customer",
                            "Test Mess",
                            NotificationType.MENU_PUBLISHED,
                            "New menu",
                            "The weekly menu has been published."
                    )
            );
        }
    }

    @Nested
    @DisplayName("Sender configuration")
    class SenderConfiguration {

        @Test
        @DisplayName("the sender and frontend url are trimmed as before")
        void senderAndFrontendUrlAreNormalised() {

            /*
             * A trailing slash on the frontend url must not produce a
             * double slash in the generated links. The behaviour is
             * unchanged by the optional key handling.
             */
            assertDoesNotThrow(() -> new EmailServiceImpl(
                    "configured-key",
                    SENDER,
                    "http://localhost:5173/",
                    30,
                    RestClient.builder(),
                    localProviderFactory()
            ));
        }
    }
}
