package com.smartmess.backend.service;

/**
 * Processes an AppSumo webhook delivery.
 */
public interface AppSumoWebhookService {

    /**
     * Verifies and processes one AppSumo webhook delivery.
     *
     * <p>The signature is verified before the payload is parsed, and
     * the payload is never processed when the signature is invalid.
     *
     * <p>The event is recorded and the licence state is changed in
     * one transaction. The method returns only after that transaction
     * has committed.
     *
     * @param rawBody    the exact bytes of the request body.
     * @param timestamp  the X-Appsumo-Timestamp header value.
     * @param signature  the X-Appsumo-Signature header value.
     * @return the outcome of the delivery.
     */
    WebhookOutcome handleWebhook(
            byte[] rawBody,
            String timestamp,
            String signature);

    /**
     * Reconciles an unmatched license key with a key record that has
     * since been linked to a licence.
     *
     * <p>The ordering watermark of the unmatched key is transferred
     * to the linked key record, so that an event that was recorded
     * while the key was unmatched, for example a deactivation, is not
     * lost. A later event for the key is then compared against the
     * transferred watermark.
     *
     * @param licenseKey the complete license key, which is never
     *                   stored.
     * @return true when an unmatched record was found and
     *         reconciled.
     */
    boolean reconcileUnmatchedKey(String licenseKey);

    /**
     * The result of processing one webhook delivery.
     *
     * @param event    the AppSumo event that was processed.
     * @param outcome  how the delivery was handled.
     */
    record WebhookOutcome(
            String event,
            Outcome outcome
    ) {
    }

    /**
     * How a webhook delivery was handled.
     */
    enum Outcome {

        /*
         * The event was applied to the licence state.
         */
        APPLIED,

        /*
         * The event was already applied. A duplicate delivery is
         * harmless and changes nothing.
         */
        DUPLICATE,

        /*
         * A later event had already been applied for this license
         * key, so this event was skipped. The delivery is still
         * acknowledged.
         */
        SUPERSEDED,

        /*
         * The event was recorded but has no effect in this milestone.
         */
        IGNORED
    }
}
