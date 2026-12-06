
package com.smartmess.backend.service.intelligence.ai;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import com.smartmess.backend.security.CustomerSecurity;
import com.smartmess.backend.service.intelligence.AnalysisPeriod;
import com.smartmess.backend.service.intelligence.AnalysisPeriodResolver;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class MenuIntelligenceTriggerService {

    private final CustomerSecurity customerSecurity;

    private final AnalysisPeriodResolver periodResolver;

    private final ObjectProvider<MenuIntelligenceRunService>
            runServiceProvider;

    /**
     * Triggers an analysis for the authenticated owner's mess using
     * the saved analysis period preference.
     */
    public boolean triggerAnalysis() {

        return triggerAnalysis(null);
    }

    /**
     * Triggers an analysis for the authenticated owner's mess.
     *
     * @param overrideDays a one-time analysis period override, or null
     *                     to use the saved owner preference. An
     *                     override is never persisted.
     */
    public boolean triggerAnalysis(Integer overrideDays) {

        MenuIntelligenceRunService runService =
                runServiceProvider.getIfAvailable();

        if (runService == null) {
            throw new IllegalStateException(
                    "AI menu analysis is currently unavailable."
            );
        }

        // Resolve tenant from the authenticated account.
        Long messId = customerSecurity.getCurrentMessId();

        AnalysisPeriod period =
                periodResolver.resolve(messId, overrideDays);

        return runService.analyzeMess(
                messId,
                period.currentStart(),
                period.currentEnd(),
                period.previousStart(),
                period.previousEnd()
        );
    }
}
