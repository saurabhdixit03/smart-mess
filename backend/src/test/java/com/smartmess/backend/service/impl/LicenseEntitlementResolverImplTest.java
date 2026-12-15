package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.smartmess.backend.config.AppSumoProperties;
import com.smartmess.backend.config.LicenseTierProperties;
import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.enums.LicenseStatus;
import com.smartmess.backend.enums.LicenseTier;
import com.smartmess.backend.repository.MessLicenseRepository;
import com.smartmess.backend.service.LicenseEntitlement;

/**
 * The resolution of an entitlement from the licence of a mess.
 */
@ExtendWith(MockitoExtension.class)
class LicenseEntitlementResolverImplTest {

    private static final Long MESS_ID = 42L;

    @Mock
    private MessLicenseRepository licenseRepository;

    private LicenseTierProperties tierProperties;

    private AppSumoProperties appSumoProperties;

    private LicenseEntitlementResolverImpl resolver;

    @BeforeEach
    void setUp() {
        tierProperties = new LicenseTierProperties();
        appSumoProperties = new AppSumoProperties();
        appSumoProperties.setEnabled(true);

        resolver = new LicenseEntitlementResolverImpl(
                licenseRepository,
                tierProperties,
                appSumoProperties
        );
    }

    /**
     * A disabled integration must not change anything, whatever the
     * tier configuration says.
     *
     * <p>Turning the feature off has to mean that no mess loses
     * anything, even if a limit was configured before it was turned
     * off.
     */
    @Test
    void aDisabledIntegrationChangesNothing() {

        appSumoProperties.setEnabled(false);

        tierProperties.getTier1().setMaxCustomers(1);
        tierProperties.getTier1().setMenuIntelligenceEnabled(false);

        /*
         * The licence is never read, because the resolver returns
         * before it looks at it. The stub is therefore lenient.
         */
        lenient().when(licenseRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(license(
                        LicenseStatus.ACTIVE,
                        "TIER_1"
                )));

        LicenseEntitlement entitlement =
                resolver.entitlementOf(MESS_ID);

        assertFalse(
                entitlement.isCustomerLimitReached(1000L),
                "A disabled integration must not limit the customers."
        );

        assertTrue(
                entitlement.menuIntelligenceEnabled(),
                "A disabled integration must not switch the AI off."
        );

        assertEquals(
                LicenseTier.NONE,
                resolver.tierOf(MESS_ID),
                "A disabled integration must not report a tier."
        );
    }

    @Test
    void aMessWithoutALicenceGetsTheUnlimitedTier() {

        when(licenseRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.empty());

        LicenseEntitlement entitlement =
                resolver.entitlementOf(MESS_ID);

        assertEquals(
                LicenseTier.NONE,
                entitlement.tier(),
                "A mess without a licence has no tier."
        );

        assertFalse(
                entitlement.isCustomerLimitReached(1000L),
                "A mess without a licence must not lose the customers it "
                        + "already has."
        );

        assertEquals(
                24,
                entitlement.clampHistoryMonths(24),
                "A mess without a licence keeps the full history."
        );
    }

    @Test
    void anActiveLicenceGrantsItsTier() {

        when(licenseRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(license(
                        LicenseStatus.ACTIVE,
                        "TIER_2"
                )));

        LicenseEntitlement entitlement =
                resolver.entitlementOf(MESS_ID);

        assertEquals(
                LicenseTier.TIER_2,
                entitlement.tier(),
                "An active licence must grant its tier."
        );
    }

    @Test
    void aDeactivatedLicenceGrantsNothing() {

        when(licenseRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(license(
                        LicenseStatus.DEACTIVATED,
                        "TIER_3"
                )));

        LicenseEntitlement entitlement =
                resolver.entitlementOf(MESS_ID);

        assertEquals(
                LicenseTier.NONE,
                entitlement.tier(),
                "A deactivated licence must grant nothing. A refunded "
                        + "licence must not keep the limits of a paid tier."
        );
    }

    @Test
    void anInactiveLicenceGrantsNothing() {

        when(licenseRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(license(
                        LicenseStatus.INACTIVE,
                        "TIER_3"
                )));

        assertEquals(
                LicenseTier.NONE,
                resolver.tierOf(MESS_ID),
                "A licence that was never activated grants nothing."
        );
    }

    @Test
    void anUnknownTierGrantsNothing() {

        when(licenseRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(license(
                        LicenseStatus.ACTIVE,
                        "TIER_99"
                )));

        assertEquals(
                LicenseTier.NONE,
                resolver.tierOf(MESS_ID),
                "A tier the application does not know must not silently "
                        + "gain access."
        );
    }

    @Test
    void aMissingTierGrantsNothing() {

        when(licenseRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(license(
                        LicenseStatus.ACTIVE,
                        null
                )));

        assertEquals(
                LicenseTier.NONE,
                resolver.tierOf(MESS_ID),
                "A licence without a tier grants nothing."
        );
    }

    @Test
    void theConfiguredCustomerLimitIsEnforced() {

        tierProperties.getTier1().setMaxCustomers(10);

        when(licenseRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(license(
                        LicenseStatus.ACTIVE,
                        "TIER_1"
                )));

        LicenseEntitlement entitlement =
                resolver.entitlementOf(MESS_ID);

        assertFalse(
                entitlement.isCustomerLimitReached(9L),
                "The limit must not be reached below it."
        );

        assertTrue(
                entitlement.isCustomerLimitReached(10L),
                "The limit must be reached at it."
        );

        assertTrue(
                entitlement.isCustomerLimitReached(11L),
                "The limit must be reached above it."
        );
    }

    @Test
    void theConfiguredHistoryLimitIsEnforced() {

        tierProperties.getTier1().setMaxHistoryMonths(6);

        when(licenseRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(license(
                        LicenseStatus.ACTIVE,
                        "TIER_1"
                )));

        LicenseEntitlement entitlement =
                resolver.entitlementOf(MESS_ID);

        assertEquals(
                3,
                entitlement.clampHistoryMonths(3),
                "A window below the limit is unchanged."
        );

        assertEquals(
                6,
                entitlement.clampHistoryMonths(12),
                "A window above the limit is clamped to it."
        );

        assertEquals(
                1,
                entitlement.clampHistoryMonths(0),
                "A window of zero months is raised to one, because a "
                        + "window of zero months has no meaning."
        );
    }

    @Test
    void theConfiguredFeatureFlagsAreEnforced() {

        tierProperties.getTier1().setMenuIntelligenceEnabled(false);
        tierProperties.getTier1().setAdvancedInsightsEnabled(false);

        when(licenseRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(license(
                        LicenseStatus.ACTIVE,
                        "TIER_1"
                )));

        LicenseEntitlement entitlement =
                resolver.entitlementOf(MESS_ID);

        assertFalse(
                entitlement.menuIntelligenceEnabled(),
                "The AI must be refused for the tier."
        );

        assertFalse(
                entitlement.advancedInsightsEnabled(),
                "The insights must be refused for the tier."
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
