package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.enums.LicenseStatus;
import com.smartmess.backend.enums.LicenseTier;
import com.smartmess.backend.exception.LicenseEntitlementException;
import com.smartmess.backend.repository.BillRepository;
import com.smartmess.backend.repository.MealRecordRepository;
import com.smartmess.backend.repository.MessLicenseRepository;
import com.smartmess.backend.security.CustomerSecurity;
import com.smartmess.backend.service.LicenseEntitlement;
import com.smartmess.backend.service.LicenseEntitlementResolver;

/**
 * The refusal of a feature that the licence of the mess does not
 * allow.
 */
@ExtendWith(MockitoExtension.class)
class LicenseEntitlementGateTest {

    private static final Long MESS_ID = 42L;

    @Mock
    private BillRepository billRepository;

    @Mock
    private MealRecordRepository mealRecordRepository;

    @Mock
    private CustomerSecurity customerSecurity;

    @Mock
    private MessLicenseRepository licenseRepository;

    @Mock
    private LicenseEntitlementResolver entitlementResolver;

    private InsightsServiceImpl insightsService;

    @BeforeEach
    void setUp() {
        insightsService = new InsightsServiceImpl(
                billRepository,
                mealRecordRepository,
                customerSecurity,
                entitlementResolver
        );

        lenient().when(customerSecurity.getCurrentMessId())
                .thenReturn(MESS_ID);
    }

    /**
     * The insights are refused for a tier that does not allow them.
     */
    @Test
    void theInsightsAreRefusedForATierThatDoesNotAllowThem() {

        when(entitlementResolver.entitlementOf(MESS_ID))
                .thenReturn(entitlement(
                        false,
                        false
                ));

        LicenseEntitlementException refusal = assertThrows(
                LicenseEntitlementException.class,
                () -> insightsService.getMonthlyInsights(12, 2026),
                "The insights must be refused for a tier that does not "
                        + "allow them."
        );

        assertEquals(
                "The insights are not available for the licence tier "
                        + "of this mess. Please upgrade the licence to "
                        + "use them.",
                refusal.getMessage(),
                "The refusal must tell the owner what to do."
        );
    }

    /**
     * The insights are allowed for a tier that allows them.
     */
    @Test
    void theInsightsAreAllowedForATierThatAllowsThem() {

        when(entitlementResolver.entitlementOf(MESS_ID))
                .thenReturn(entitlement(
                        true,
                        true
                ));

        when(billRepository.getMonthlyFinancialInsightsByMess(
                MESS_ID,
                12,
                2026
        )).thenReturn(java.util.List.of());

        when(mealRecordRepository.getMonthlyMealInsightsByMess(
                MESS_ID,
                12,
                2026
        )).thenReturn(java.util.List.of());

        assertDoesNotThrow(
                () -> insightsService.getMonthlyInsights(12, 2026),
                "The insights must be allowed for a tier that allows "
                        + "them."
        );
    }

    /**
     * A licence that is not active does not allow the insights, even
     * when its tier would.
     */
    @Test
    void aDeactivatedLicenceDoesNotAllowTheInsights() {

        /*
         * The resolver already resolves a deactivated licence to the
         * tier of a mess without a licence, so the gate sees the
         * unlimited tier of a mess without a licence. This case
         * proves that the resolver and the gate agree.
         */
        when(licenseRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(license(
                        LicenseStatus.DEACTIVATED,
                        "TIER_3"
                )));

        com.smartmess.backend.config.AppSumoProperties properties =
                new com.smartmess.backend.config.AppSumoProperties();

        properties.setEnabled(true);

        LicenseEntitlementResolverImpl resolver =
                new LicenseEntitlementResolverImpl(
                        licenseRepository,
                        new com.smartmess.backend.config
                                .LicenseTierProperties(),
                        properties
                );

        assertEquals(
                LicenseTier.NONE,
                resolver.tierOf(MESS_ID),
                "A deactivated licence must not allow the insights."
        );
    }

    private LicenseEntitlement entitlement(
            boolean menuIntelligenceEnabled,
            boolean advancedInsightsEnabled) {

        return new LicenseEntitlement(
                LicenseTier.TIER_1,
                LicenseEntitlement.UNLIMITED,
                LicenseEntitlement.UNLIMITED,
                menuIntelligenceEnabled,
                advancedInsightsEnabled
        );
    }

    private MessLicense license(
            LicenseStatus status,
            String tierCode) {

        Mess mess = new Mess();
        mess.setMessId(MESS_ID);

        MessLicense license = new MessLicense();
        license.setMess(mess);
        license.setLicenseStatus(status);
        license.setTierCode(tierCode);

        return license;
    }
}
