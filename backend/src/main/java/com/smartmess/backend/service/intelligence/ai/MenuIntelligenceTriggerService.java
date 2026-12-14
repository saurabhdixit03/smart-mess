
package com.smartmess.backend.service.intelligence.ai;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import com.smartmess.backend.exception.LicenseEntitlementException;
import com.smartmess.backend.security.CustomerSecurity;
import com.smartmess.backend.service.LicenseEntitlement;
import com.smartmess.backend.service.LicenseEntitlementResolver;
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

    private final LicenseEntitlementResolver entitlementResolver;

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

        /*
         * The licence tier may not allow the AI at all. The check is
         * here rather than in the controller, because the scheduler
         * reaches the analysis through the run service as well, and
         * both paths have to obey the same rule.
         */
        LicenseEntitlement entitlement = entitlementResolver
                .entitlementOf(messId);

        if (!entitlement.menuIntelligenceEnabled()) {
            throw new LicenseEntitlementException(
                    "The menu intelligence is not available for the "
                            + "licence tier of this mess. Please upgrade "
                            + "the licence to use it."
            );
        }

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
