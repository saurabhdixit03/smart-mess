package com.smartmess.backend.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * Validates that a value is exactly one of the supported menu
 * intelligence analysis period lengths.
 *
 * A minimum and maximum range check is not sufficient, because the
 * supported values are a fixed set rather than a continuous range.
 */
@Documented
@Constraint(validatedBy = SupportedAnalysisPeriodValidator.class)
@Target({
        ElementType.FIELD,
        ElementType.PARAMETER,
        ElementType.METHOD,
        ElementType.RECORD_COMPONENT,
        ElementType.ANNOTATION_TYPE
})
@Retention(RetentionPolicy.RUNTIME)
public @interface SupportedAnalysisPeriod {

    String message() default
            "Analysis period must be one of [7, 15, 30] days.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
