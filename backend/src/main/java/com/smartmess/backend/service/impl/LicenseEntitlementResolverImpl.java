package com.smartmess.backend.service.impl;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.smartmess.backend.config.AppSumoProperties;
import com.smartmess.backend.config.LicenseTierProperties;
import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.enums.LicenseStatus;
import com.smartmess.backend.enums.LicenseTier;
import com.smartmess.backend.repository.MessLicenseRepository;
import com.smartmess.backend.service.LicenseEntitlement;
import com.smartmess.backend.service.LicenseEntitlementResolver;

/**
 * Resolves the entitlement of a mess from its licence.
 *
 * <p>A licence that is not active grants nothing. A deactivated
 * licence, which is what a refund produces, therefore falls back to
 * the limits of a mess without a licence.
 */
@Service
public class LicenseEntitlementResolverImpl
        implements LicenseEntitlementResolver {

    private final MessLicenseRepository licenseRepository;

    private final LicenseTierProperties tierProperties;

    private final AppSumoProperties appSumoProperties;

    public LicenseEntitlementResolverImpl(
            MessLicenseRepository licenseRepository,
            LicenseTierProperties tierProperties,
            AppSumoProperties appSumoProperties) {

        this.licenseRepository = licenseRepository;
        this.tierProperties = tierProperties;
        this.appSumoProperties = appSumoProperties;
    }

    @Override
    @Transactional(readOnly = true)
    public LicenseEntitlement entitlementOf(Long messId) {

        if (!appSumoProperties.isEnabled()) {
            /*
             * The integration is off, so it must not change anything.
             * Every mess keeps the limits it had before the licensing
             * integration existed, whatever the tier configuration
             * says.
             */
            return tierProperties.entitlementOf(LicenseTier.NONE);
        }

        Optional<MessLicense> license = licenseRepository
                .findByMess_MessId(messId);

        if (license.isEmpty()) {
            return tierProperties.entitlementOf(LicenseTier.NONE);
        }

        return entitlementOf(license.get());
    }

    @Override
    public LicenseEntitlement entitlementOf(String tierCode) {

        return tierProperties.entitlementOf(tierOfCode(tierCode));
    }

    @Override
    @Transactional(readOnly = true)
    public LicenseTier tierOf(Long messId) {

        if (!appSumoProperties.isEnabled()) {
            return LicenseTier.NONE;
        }

        Optional<MessLicense> license = licenseRepository
                .findByMess_MessId(messId);

        if (license.isEmpty()) {
            return LicenseTier.NONE;
        }

        return tierOfLicense(license.get());
    }

    /**
     * The tier of a licence.
     *
     * <p>A licence that is not active has no tier. The tier of a
     * deactivated or never activated licence is not read, because a
     * licence that grants nothing must not report a paid tier.
     */
    private LicenseTier tierOfLicense(MessLicense license) {

        if (license.getLicenseStatus() != LicenseStatus.ACTIVE) {
            return LicenseTier.NONE;
        }

        return tierOfCode(license.getTierCode());
    }

    private LicenseEntitlement entitlementOf(MessLicense license) {

        /*
         * A licence that is not active grants nothing. The tier of a
         * deactivated licence is not read, because a refunded licence
         * must not keep the limits of a paid tier.
         */
        return tierProperties.entitlementOf(
                tierOfLicense(license)
        );
    }

    /**
     * The tier of a tier code.
     *
     * <p>An unknown or missing tier code is the tier of a mess without
     * a licence, so that a licence with a tier the application does
     * not know never silently gains access.
     */
    private LicenseTier tierOfCode(String tierCode) {

        if (tierCode == null || tierCode.isBlank()) {
            return LicenseTier.NONE;
        }

        try {
            return LicenseTier.valueOf(tierCode.trim().toUpperCase());

        } catch (IllegalArgumentException exception) {
            return LicenseTier.NONE;
        }
    }
}
