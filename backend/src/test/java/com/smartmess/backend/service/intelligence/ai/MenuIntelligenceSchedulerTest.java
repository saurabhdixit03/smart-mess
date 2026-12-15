
package com.smartmess.backend.service.intelligence.ai;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.enums.LicenseTier;
import com.smartmess.backend.repository.MessRepository;
import com.smartmess.backend.scheduler.MenuIntelligenceScheduler;
import com.smartmess.backend.service.LicenseEntitlement;
import com.smartmess.backend.service.LicenseEntitlementResolver;
import com.smartmess.backend.service.intelligence.AnalysisPeriod;
import com.smartmess.backend.service.intelligence.AnalysisPeriodResolver;

@ExtendWith(MockitoExtension.class)
class MenuIntelligenceSchedulerTest {

    @Mock
    private MessRepository messRepository;

    @Mock
    private AnalysisPeriodResolver periodResolver;

    @Mock
    private MenuIntelligenceRunService runService;

    @Mock
    private LicenseEntitlementResolver entitlementResolver;

    private MenuIntelligenceScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new MenuIntelligenceScheduler(
                messRepository,
                periodResolver,
                runService,
                entitlementResolver
        );

        lenient().when(
                entitlementResolver.entitlementOf(anyLong()))
                .thenReturn(new LicenseEntitlement(
                        LicenseTier.NONE,
                        LicenseEntitlement.UNLIMITED,
                        LicenseEntitlement.UNLIMITED,
                        true,
                        true
                ));
    }

    @Test
    void shouldNotExecuteBeforeApplicationReady() {
        scheduler.analyzeAllMesses();

        verifyNoInteractions(messRepository, runService);
    }

    @Test
    void shouldProcessAllMessesWithResolvedPeriods() {
        scheduler.onApplicationReady();

        Mess firstMess = new Mess();
        firstMess.setMessId(1L);

        Mess secondMess = new Mess();
        secondMess.setMessId(2L);

        when(messRepository.findAll())
                .thenReturn(List.of(firstMess, secondMess));

        LocalDate currentStart = LocalDate.of(2026, 11, 26);
        LocalDate currentEnd = LocalDate.of(2026, 12, 2);
        LocalDate previousStart = LocalDate.of(2026, 11, 19);
        LocalDate previousEnd = LocalDate.of(2026, 11, 25);

        when(periodResolver.resolve(eq(1L), isNull()))
                .thenReturn(period(
                        currentStart, currentEnd,
                        previousStart, previousEnd));

        when(periodResolver.resolve(eq(2L), isNull()))
                .thenReturn(period(
                        currentStart, currentEnd,
                        previousStart, previousEnd));

        scheduler.analyzeAllMesses();

        verify(runService).analyzeMess(
                1L,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );

        verify(runService).analyzeMess(
                2L,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );

        verify(messRepository).findAll();
    }

    @Test
    void shouldUseEachMessOwnSavedPeriodPreference() {
        scheduler.onApplicationReady();

        Mess firstMess = new Mess();
        firstMess.setMessId(1L);

        Mess secondMess = new Mess();
        secondMess.setMessId(2L);

        when(messRepository.findAll())
                .thenReturn(List.of(firstMess, secondMess));

        when(periodResolver.resolve(eq(1L), isNull()))
                .thenReturn(period(
                        LocalDate.of(2026, 11, 26),
                        LocalDate.of(2026, 12, 2),
                        LocalDate.of(2026, 11, 19),
                        LocalDate.of(2026, 11, 25)));

        when(periodResolver.resolve(eq(2L), isNull()))
                .thenReturn(period(
                        LocalDate.of(2026, 11, 18),
                        LocalDate.of(2026, 12, 2),
                        LocalDate.of(2026, 11, 3),
                        LocalDate.of(2026, 11, 17)));

        scheduler.analyzeAllMesses();

        verify(periodResolver).resolve(1L, null);
        verify(periodResolver).resolve(2L, null);

        verify(runService).analyzeMess(
                eq(1L),
                eq(LocalDate.of(2026, 11, 26)),
                eq(LocalDate.of(2026, 12, 2)),
                eq(LocalDate.of(2026, 11, 19)),
                eq(LocalDate.of(2026, 11, 25)));

        verify(runService).analyzeMess(
                eq(2L),
                eq(LocalDate.of(2026, 11, 18)),
                eq(LocalDate.of(2026, 12, 2)),
                eq(LocalDate.of(2026, 11, 3)),
                eq(LocalDate.of(2026, 11, 17)));
    }

    @Test
    void shouldContinueProcessingWhenOneMessFails() {
        scheduler.onApplicationReady();

        Mess firstMess = new Mess();
        firstMess.setMessId(1L);

        Mess secondMess = new Mess();
        secondMess.setMessId(2L);

        when(messRepository.findAll())
                .thenReturn(List.of(firstMess, secondMess));

        when(periodResolver.resolve(anyLong(), isNull()))
                .thenReturn(period(
                        LocalDate.of(2026, 11, 26),
                        LocalDate.of(2026, 12, 2),
                        LocalDate.of(2026, 11, 19),
                        LocalDate.of(2026, 11, 25)));

        when(runService.analyzeMess(
                eq(1L), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("Simulated failure"));

        when(runService.analyzeMess(
                eq(2L), any(), any(), any(), any()))
                .thenReturn(true);

        scheduler.analyzeAllMesses();

        verify(runService).analyzeMess(
                eq(1L), any(), any(), any(), any());

        verify(runService).analyzeMess(
                eq(2L), any(), any(), any(), any());
    }

    @Test
    void shouldContinueWhenAnalysisReturnsFalse() {
        scheduler.onApplicationReady();

        Mess firstMess = new Mess();
        firstMess.setMessId(1L);

        Mess secondMess = new Mess();
        secondMess.setMessId(2L);

        when(messRepository.findAll())
                .thenReturn(List.of(firstMess, secondMess));

        when(periodResolver.resolve(anyLong(), isNull()))
                .thenReturn(period(
                        LocalDate.of(2026, 11, 26),
                        LocalDate.of(2026, 12, 2),
                        LocalDate.of(2026, 11, 19),
                        LocalDate.of(2026, 11, 25)));

        when(runService.analyzeMess(
                eq(1L), any(), any(), any(), any()))
                .thenReturn(false);

        when(runService.analyzeMess(
                eq(2L), any(), any(), any(), any()))
                .thenReturn(true);

        scheduler.analyzeAllMesses();

        verify(runService).analyzeMess(
                eq(1L), any(), any(), any(), any());

        verify(runService).analyzeMess(
                eq(2L), any(), any(), any(), any());
    }

    private AnalysisPeriod period(
            LocalDate currentStart,
            LocalDate currentEnd,
            LocalDate previousStart,
            LocalDate previousEnd) {

        return new AnalysisPeriod(
                7,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );
    }
}
