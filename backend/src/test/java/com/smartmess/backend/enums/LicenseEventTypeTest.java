package com.smartmess.backend.enums;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LicenseEventTypeTest {

    @Test
    void purchaseHasPriorityZero() {
        assertEquals(0, LicenseEventType.PURCHASE.getPriority());
    }

    @Test
    void activateUpgradeDowngradeAndMigrateHavePriorityOne() {

        assertEquals(1, LicenseEventType.ACTIVATE.getPriority());
        assertEquals(1, LicenseEventType.UPGRADE.getPriority());
        assertEquals(1, LicenseEventType.DOWNGRADE.getPriority());
        assertEquals(1, LicenseEventType.MIGRATE.getPriority());
    }

    @Test
    void deactivateHasPriorityTwo() {
        assertEquals(2, LicenseEventType.DEACTIVATE.getPriority());
    }

    @Test
    void deactivateOutranksActivateOnAnEqualCreatedAt() {

        /*
         * A refund must always win a tie against an activation.
         */
        assertTrue(
                LicenseEventType.DEACTIVATE.getPriority()
                        > LicenseEventType.ACTIVATE.getPriority()
        );
    }

    @Test
    void purchaseIsOutrankedByEveryOtherEventType() {

        for (LicenseEventType type : LicenseEventType.values()) {

            if (type == LicenseEventType.PURCHASE) {
                continue;
            }

            assertTrue(
                    type.getPriority()
                            > LicenseEventType.PURCHASE.getPriority(),
                    type + " must outrank PURCHASE."
            );
        }
    }
}
