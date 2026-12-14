package com.smartmess.backend.enums;

/**
 * The status of a mess owner account.
 *
 * <p>Only {@link #ACTIVE} may authenticate. Every other value is
 * refused by the login, by an existing token and by a WebSocket
 * connection, because every authentication path resolves the account
 * from the database.
 *
 * <p>The two inactive values are deliberately distinct:
 *
 * <ul>
 *   <li>{@link #INACTIVE} is an administrative suspension. The account
 *       was disabled by a person, and only a person may enable it
 *       again.</li>
 *   <li>{@link #SUSPENDED} is a commercial suspension. The licence of
 *       the mess was deactivated, for example by a refund, and a
 *       reactivation of the licence enables the account again.</li>
 * </ul>
 *
 * <p>Keeping them apart matters because a reactivation must never
 * silently enable an account that a person disabled on purpose.
 *
 * <p>The column is a {@code VARCHAR(20)}, so a new value needs no
 * migration.
 */
public enum MessOwnerStatus {

    /*
     * The account may authenticate and use the application.
     */
    ACTIVE,

    /*
     * The account was disabled administratively. It does not
     * authenticate, and a licence reactivation does not enable it.
     */
    INACTIVE,

    /*
     * The account was suspended because the licence of its mess was
     * deactivated. It does not authenticate, and a reactivation of the
     * licence enables it again.
     */
    SUSPENDED
}
