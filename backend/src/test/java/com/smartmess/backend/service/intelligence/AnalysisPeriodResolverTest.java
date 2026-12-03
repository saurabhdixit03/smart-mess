package com.smartmess.backend.service.intelligence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.smartmess.backend.entity.MessSettings;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.repository.MessSettingsRepository;

@ExtendWith(MockitoExtension.class)
class AnalysisPeriodResolverTest {

    private static final Long MESS_ID = 1L;

    /*
     * A fixed clock in the application time zone. The instant is
     * 2026-12-03T10:00:00+05:30, so the last completed day is
     * 2026-12-02.
     */
    private static final Clock FIXED_CLOCK =
            Clock.fixed(
                    Instant.parse("2026-12-03T04:30:00Z"),
                    ZoneId.of("Asia/Kolkata")
            );

    @Mock
    private MessSettingsRepository messSettingsRepository;

    private AnalysisPeriodResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new AnalysisPeriodResolver(
                messSettingsRepository,
                FIXED_CLOCK
        );
    }

    @Test
    void shouldResolveSevenDayPeriodByDefault() {

        when(messSettingsRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.empty());

        AnalysisPeriod period = resolver.resolve(MESS_ID, null);

        assertEquals(7, period.periodDays());
        assertEquals(LocalDate.of(2026, 11, 26), period.currentStart());
        assertEquals(LocalDate.of(2026, 12, 2), period.currentEnd());
        assertEquals(LocalDate.of(2026, 11, 19), period.previousStart());
        assertEquals(LocalDate.of(2026, 11, 25), period.previousEnd());
    }

    @Test
    void shouldUseSavedPreference() {

        when(messSettingsRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(settingsWith(15)));

        AnalysisPeriod period = resolver.resolve(MESS_ID, null);

        assertEquals(15, period.periodDays());
        assertEquals(LocalDate.of(2026, 11, 18), period.currentStart());
        assertEquals(LocalDate.of(2026, 12, 2), period.currentEnd());
        assertEquals(LocalDate.of(2026, 11, 3), period.previousStart());
        assertEquals(LocalDate.of(2026, 11, 17), period.previousEnd());
    }

    @Test
    void shouldTreatNullSavedValueAsDefault() {

        when(messSettingsRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(settingsWith(null)));

        AnalysisPeriod period = resolver.resolve(MESS_ID, null);

        assertEquals(7, period.periodDays());
    }

    @Test
    void shouldPreferOverrideOverSavedPreference() {

        AnalysisPeriod period = resolver.resolve(MESS_ID, 30);

        assertEquals(30, period.periodDays());
        assertEquals(LocalDate.of(2026, 11, 3), period.currentStart());
        assertEquals(LocalDate.of(2026, 12, 2), period.currentEnd());

        /*
         * An override does not read the saved preference at all.
         */
        verifyNoInteractions(messSettingsRepository);
    }

    @Test
    void shouldNotPersistOverride() {

        resolver.resolve(MESS_ID, 30);

        /*
         * The resolver never writes the saved preference, so an
         * override is never persisted.
         */
        verify(messSettingsRepository, never()).save(
                any(MessSettings.class));
    }

    @Test
    void shouldAnchorCurrentPeriodEndToYesterday() {

        when(messSettingsRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.empty());

        AnalysisPeriod period = resolver.resolve(MESS_ID, null);

        assertEquals(
                LocalDate.now(FIXED_CLOCK).minusDays(1),
                period.currentEnd()
        );
    }

    @Test
    void shouldExcludeCurrentDay() {

        when(messSettingsRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.empty());

        AnalysisPeriod period = resolver.resolve(MESS_ID, null);

        assertTrue(
                period.currentEnd()
                        .isBefore(LocalDate.now(FIXED_CLOCK)),
                "The current window must not include the current day."
        );
    }

    @Test
    void shouldProduceEqualLengthWindows() {

        for (Integer days : AnalysisPeriodResolver.SUPPORTED_PERIOD_DAYS) {

            AnalysisPeriod period = resolver.resolve(MESS_ID, days);

            long currentLength = java.time.temporal.ChronoUnit.DAYS
                    .between(
                            period.currentStart(),
                            period.currentEnd()
                    ) + 1;

            long previousLength = java.time.temporal.ChronoUnit.DAYS
                    .between(
                            period.previousStart(),
                            period.previousEnd()
                    ) + 1;

            assertEquals(days.intValue(), currentLength);
            assertEquals(days.intValue(), previousLength);
        }
    }

    @Test
    void shouldProduceNonOverlappingWindows() {

        for (Integer days : AnalysisPeriodResolver.SUPPORTED_PERIOD_DAYS) {

            AnalysisPeriod period = resolver.resolve(MESS_ID, days);

            assertTrue(
                    period.previousEnd()
                            .isBefore(period.currentStart()),
                    "The previous window must not overlap the current "
                            + "window."
            );
        }
    }

    @Test
    void shouldProduceContiguousWindows() {

        for (Integer days : AnalysisPeriodResolver.SUPPORTED_PERIOD_DAYS) {

            AnalysisPeriod period = resolver.resolve(MESS_ID, days);

            assertEquals(
                    period.currentStart(),
                    period.previousEnd().plusDays(1)
            );
        }
    }

    @Test
    void shouldSupportAllThreeLengths() {

        assertEquals(7, resolver.resolve(MESS_ID, 7).periodDays());
        assertEquals(15, resolver.resolve(MESS_ID, 15).periodDays());
        assertEquals(30, resolver.resolve(MESS_ID, 30).periodDays());
    }

    @Test
    void shouldRejectUnsupportedOverride() {

        assertThrows(
                BusinessException.class,
                () -> resolver.resolve(MESS_ID, 10)
        );

        assertThrows(
                BusinessException.class,
                () -> resolver.resolve(MESS_ID, 14)
        );

        assertThrows(
                BusinessException.class,
                () -> resolver.resolve(MESS_ID, 20)
        );

        assertThrows(
                BusinessException.class,
                () -> resolver.resolve(MESS_ID, 31)
        );

        assertThrows(
                BusinessException.class,
                () -> resolver.resolve(MESS_ID, 0)
        );
    }

    @Test
    void shouldRejectNullPeriodWhenValidatedDirectly() {

        assertThrows(
                BusinessException.class,
                () -> AnalysisPeriodResolver.validatePeriodDays(null)
        );
    }

    @Test
    void shouldAcceptSupportedPeriodWhenValidatedDirectly() {

        AnalysisPeriodResolver.validatePeriodDays(7);
        AnalysisPeriodResolver.validatePeriodDays(15);
        AnalysisPeriodResolver.validatePeriodDays(30);
    }

    private MessSettings settingsWith(Integer analysisPeriodDays) {

        MessSettings settings = new MessSettings();
        settings.setAnalysisPeriodDays(analysisPeriodDays);

        return settings;
    }

    private static void assertTrue(
            boolean condition,
            String message) {

        org.junit.jupiter.api.Assertions.assertTrue(condition, message);
    }
}
