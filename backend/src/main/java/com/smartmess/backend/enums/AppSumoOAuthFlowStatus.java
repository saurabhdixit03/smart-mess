package com.smartmess.backend.enums;

/**
 * The state of one pending AppSumo OAuth account linking flow.
 *
 * <p>A flow is created when an owner starts a linking attempt, it is
 * staged when the AppSumo callback has retrieved the licence, and it
 * is confirmed when the owner explicitly confirms the staged licence.
 *
 * <p>The outcome is recorded explicitly rather than being inferred
 * from the absence of data. {@code consumed_at} alone cannot tell a
 * successful confirmation from a flow that merely expired and was
 * cleaned up, and reporting an expired flow as linked would be a
 * false statement about the licence.
 */
public enum AppSumoOAuthFlowStatus {

    /*
     * The flow was created and nothing has been staged yet.
     */
    PENDING,

    /*
     * The AppSumo licence was retrieved and is staged, encrypted,
     * and awaiting the owner's confirmation.
     */
    STAGED,

    /*
     * The licence was linked to the mess successfully.
     *
     * <p>This is the only state that means the licence was linked.
     */
    CONFIRMED,

    /*
     * The flow expired before it was confirmed and was cleaned up.
     *
     * <p>The licence was never linked.
     */
    EXPIRED,

    /*
     * A newer flow for the same owner replaced this one.
     *
     * <p>The licence was never linked.
     */
    SUPERSEDED
}
