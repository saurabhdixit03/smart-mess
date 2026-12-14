package com.smartmess.backend.config;

import java.util.HashMap;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import com.smartmess.backend.enums.LicenseTier;
import com.smartmess.backend.service.LicenseEntitlement;

import lombok.Getter;
import lombok.Setter;

/**
 * The limits of every licence tier.
 *
 * <p>The limits are configuration, not code, because they are a
 * commercial decision. A tier is changed by a configuration change and
 * not by a release, and the support team can adjust a tier without
 * deploying.
 *
 * <h2>Why the defaults grant what the application already granted</h2>
 *
 * <p>Every tier of this default configuration is unlimited. That is
 * deliberate. The licensing integration has to be safe to enable, and
 * the pricing intent of the tiers is a business decision that has not
 * been made yet. Until it is made, a licence may not take anything
 * away from a mess that already had it.
 *
 * <p>Setting a limit here is therefore an explicit, deliberate act.
 * When the real limits are decided, they are written into
 * {@code application.properties} or into the environment, and no code
 * changes.
 */
@Component
@ConfigurationProperties(prefix = "app.licensing")
@Getter
@Setter
public class LicenseTierProperties {

    /*
     * The limits of the tier of a mess that has no licence.
     *
     * <p>It is unlimited, so a mess that has not linked a licence does
     * not lose anything it had before the integration existed.
     */
    private Tier none = new Tier(
            LicenseEntitlement.UNLIMITED,
            LicenseEntitlement.UNLIMITED,
            true,
            true
    );

    private Tier tier1 = new Tier(
            LicenseEntitlement.UNLIMITED,
            LicenseEntitlement.UNLIMITED,
            true,
            true
    );

    private Tier tier2 = new Tier(
            LicenseEntitlement.UNLIMITED,
            LicenseEntitlement.UNLIMITED,
            true,
            true
    );

    private Tier tier3 = new Tier(
            LicenseEntitlement.UNLIMITED,
            LicenseEntitlement.UNLIMITED,
            true,
            true
    );

    /**
     * The entitlement of a tier.
     *
     * @param maxCustomers             the customer limit, or a negative
     *                                 value for no limit.
     * @param maxHistoryMonths         the AI history limit, or a
     *                                 negative value for no limit.
     * @param menuIntelligenceEnabled  whether the AI may be used.
     * @param advancedInsightsEnabled  whether the advanced insights may
     *                                 be used.
     */
    @Getter
    @Setter
    public static class Tier {

        private int maxCustomers = LicenseEntitlement.UNLIMITED;

        private int maxHistoryMonths = LicenseEntitlement.UNLIMITED;

        private boolean menuIntelligenceEnabled = true;

        private boolean advancedInsightsEnabled = true;

        public Tier() {
        }

        public Tier(
                int maxCustomers,
                int maxHistoryMonths,
                boolean menuIntelligenceEnabled,
                boolean advancedInsightsEnabled) {

            this.maxCustomers = maxCustomers;
            this.maxHistoryMonths = maxHistoryMonths;
            this.menuIntelligenceEnabled = menuIntelligenceEnabled;
            this.advancedInsightsEnabled = advancedInsightsEnabled;
        }
    }

    /**
     * The entitlement of a tier.
     */
    public LicenseEntitlement entitlementOf(LicenseTier tier) {

        Tier configured = tierConfiguration(tier);

        return new LicenseEntitlement(
                tier,
                configured.getMaxCustomers(),
                configured.getMaxHistoryMonths(),
                configured.isMenuIntelligenceEnabled(),
                configured.isAdvancedInsightsEnabled()
        );
    }

    private Tier tierConfiguration(LicenseTier tier) {

        Map<LicenseTier, Tier> byTier = new HashMap<>();

        byTier.put(LicenseTier.NONE, none);
        byTier.put(LicenseTier.TIER_1, tier1);
        byTier.put(LicenseTier.TIER_2, tier2);
        byTier.put(LicenseTier.TIER_3, tier3);

        Tier configured = byTier.get(tier);

        /*
         * A tier that is not configured falls back to the limits of
         * the tier of a mess without a licence, so that an unknown
         * tier never silently gains access.
         */
        return configured == null ? none : configured;
    }
}
