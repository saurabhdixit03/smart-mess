package com.smartmess.backend.service.intelligence;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.repository.MessSettingsRepository;

/**
 * Resolves the menu intelligence analysis period for a mess.
 *
 * This is the single source of truth for analysis periods. The
 * scheduler and the manual trigger both use it, so every analysis run
 * applies the same period rules.
 *
 * The period length is the owner's saved preference. A one-time manual
 * override takes precedence for that run only and is never persisted.
 *
 * The current window ends on the last completed day in the configured
 * application time zone, so partial current-day feedback is never
 * included. The previous window has the same length and never overlaps
 * the current window.
 */
@Component
public class AnalysisPeriodResolver {

    /**
     * The supported analysis period lengths in days.
     */
    public static final List<Integer> SUPPORTED_PERIOD_DAYS =
            List.of(7, 15, 30);

    /**
     * The period applied when a mess has no saved preference.
     */
    public static final int DEFAULT_PERIOD_DAYS = 7;

    private final MessSettingsRepository messSettingsRepository;

    private final Clock clock;

    public AnalysisPeriodResolver(
            MessSettingsRepository messSettingsRepository,
            Clock clock) {

        this.messSettingsRepository = messSettingsRepository;
        this.clock = clock;
    }

    /**
     * Resolves the analysis period for a mess.
     *
     * @param messId       the mess being analysed
     * @param overrideDays a one-time period override, or null to use
     *                     the saved preference
     * @return the resolved period
     */
    public AnalysisPeriod resolve(
            Long messId,
            Integer overrideDays) {

        int periodDays = resolvePeriodDays(messId, overrideDays);

        return buildPeriod(periodDays);
    }

    /**
     * Determines the period length to use.
     *
     * An override always wins over the saved preference. The saved
     * preference is only read, never written, so an override is never
     * persisted.
     */
    private int resolvePeriodDays(
            Long messId,
            Integer overrideDays) {

        if (overrideDays != null) {

            validatePeriodDays(overrideDays);

            return overrideDays;
        }

        return findSavedPeriodDays(messId)
                .orElse(DEFAULT_PERIOD_DAYS);
    }

    /**
     * Reads the saved preference for a mess.
     *
     * A mess without a settings record, or with a settings record that
     * has no stored period, falls back to the default period.
     */
    private Optional<Integer> findSavedPeriodDays(Long messId) {

        if (messId == null) {
            return Optional.empty();
        }

        return messSettingsRepository
                .findByMess_MessId(messId)
                .map(settings -> settings.getAnalysisPeriodDays())
                .filter(days -> days != null)
                .filter(days -> SUPPORTED_PERIOD_DAYS.contains(days));
    }

    /**
     * Builds the current and previous windows for a period length.
     */
    private AnalysisPeriod buildPeriod(int periodDays) {

        /*
         * The current window ends on the last completed day, using the
         * configured application clock and time zone.
         */
        LocalDate currentEnd =
                LocalDate.now(clock).minusDays(1);

        LocalDate currentStart =
                currentEnd.minusDays(periodDays - 1L);

        LocalDate previousEnd =
                currentStart.minusDays(1);

        LocalDate previousStart =
                previousEnd.minusDays(periodDays - 1L);

        return new AnalysisPeriod(
                periodDays,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );
    }

    /**
     * Validates that a period length is one of the supported values.
     */
    public static void validatePeriodDays(Integer periodDays) {

        if (periodDays == null) {
            throw new BusinessException(
                    "Analysis period is required.");
        }

        if (!SUPPORTED_PERIOD_DAYS.contains(periodDays)) {
            throw new BusinessException(
                    "Analysis period must be one of "
                            + SUPPORTED_PERIOD_DAYS
                            + " days.");
        }
    }
}
