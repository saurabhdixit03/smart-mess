package com.smartmess.backend.validation;

import java.util.List;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * Validates that a value is exactly one of the supported menu
 * intelligence analysis period lengths.
 */
public class SupportedAnalysisPeriodValidator
        implements ConstraintValidator<
                SupportedAnalysisPeriod,
                Integer> {

    private static final List<Integer> SUPPORTED_PERIOD_DAYS =
            List.of(7, 15, 30);

    @Override
    public boolean isValid(
            Integer value,
            ConstraintValidatorContext context) {

        if (value == null) {
            return true;
        }

        return SUPPORTED_PERIOD_DAYS.contains(value);
    }
}
