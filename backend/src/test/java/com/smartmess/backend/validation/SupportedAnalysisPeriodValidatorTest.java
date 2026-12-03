package com.smartmess.backend.validation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SupportedAnalysisPeriodValidatorTest {

    private SupportedAnalysisPeriodValidator validator;

    @BeforeEach
    void setUp() {
        validator = new SupportedAnalysisPeriodValidator();
    }

    @Test
    void shouldAcceptSevenFifteenAndThirty() {

        assertTrue(validator.isValid(7, null));
        assertTrue(validator.isValid(15, null));
        assertTrue(validator.isValid(30, null));
    }

    @Test
    void shouldRejectEveryOtherValue() {

        int[] unsupported = {
                0, 1, 5, 6, 8, 9, 10, 11, 12, 13, 14,
                16, 20, 25, 28, 29, 31, 45, 60, 365
        };

        for (int value : unsupported) {

            assertFalse(
                    validator.isValid(value, null),
                    "The value " + value + " must not be accepted."
            );
        }
    }

    @Test
    void shouldRejectNegativeValues() {

        assertFalse(validator.isValid(-7, null));
        assertFalse(validator.isValid(-1, null));
    }

    @Test
    void shouldTreatNullAsValidForNotNullHandling() {

        assertTrue(
                validator.isValid(null, null),
                "A null value is handled by the not-null constraint."
        );
    }
}
