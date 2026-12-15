
package com.smartmess.backend.scheduler;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.repository.MessRepository;
import com.smartmess.backend.service.LicenseEntitlement;
import com.smartmess.backend.service.LicenseEntitlementResolver;
import com.smartmess.backend.service.intelligence.AnalysisPeriod;
import com.smartmess.backend.service.intelligence.AnalysisPeriodResolver;
import com.smartmess.backend.service.intelligence.ai.MenuIntelligenceRunService;

@Component
@ConditionalOnProperty(
        name = "spring.ai.model.chat",
        havingValue = "google-genai"
)
public class MenuIntelligenceScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(MenuIntelligenceScheduler.class);

    private final MessRepository messRepository;
    private final AnalysisPeriodResolver periodResolver;
    private final MenuIntelligenceRunService runService;
    private final LicenseEntitlementResolver entitlementResolver;

    private final AtomicBoolean analysisRunning =
            new AtomicBoolean(false);

    private volatile boolean applicationReady;

    public MenuIntelligenceScheduler(
            MessRepository messRepository,
            AnalysisPeriodResolver periodResolver,
            MenuIntelligenceRunService runService,
            LicenseEntitlementResolver entitlementResolver) {

        this.messRepository = messRepository;
        this.periodResolver = periodResolver;
        this.runService = runService;
        this.entitlementResolver = entitlementResolver;
    }

    /*
     * Wait until application startup and initialization finish.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        applicationReady = true;
    }

    /*
     * Runs every Saturday at 11 PM by default.
     * The cron expression can be overridden for development testing.
     */
    @Scheduled(
            cron = "${app.menu-intelligence.scheduler.cron:0 0 23 ? * SAT}",
            zone = "${app.menu-intelligence.scheduler.zone:Asia/Kolkata}"
    )
    public void analyzeAllMesses() {

        if (!applicationReady) {
            return;
        }

        /*
         * Prevent overlapping executions within this application instance.
         */
        if (!analysisRunning.compareAndSet(false, true)) {
            log.warn(
                    "Previous menu intelligence cycle is still running. "
                            + "Skipping this trigger."
            );
            return;
        }

        try {
            List<Mess> messes = messRepository.findAll();

            for (Mess mess : messes) {
                Long messId = mess.getMessId();

                try {
                    /*
                     * A mess whose licence tier does not allow the AI
                     * is skipped. The scheduler must not spend the AI
                     * budget of the application on a mess that is not
                     * entitled to it.
                     */
                    LicenseEntitlement entitlement =
                            entitlementResolver.entitlementOf(messId);

                    if (!entitlement.menuIntelligenceEnabled()) {
                        log.info(
                                "Skipping menu intelligence analysis. "
                                        + "The licence tier of the mess "
                                        + "does not allow it. messId={}",
                                messId
                        );
                        continue;
                    }

                    /*
                     * Each mess uses its own saved analysis period
                     * preference.
                     */
                    AnalysisPeriod period =
                            periodResolver.resolve(messId, null);

                    log.info(
                            "Starting menu intelligence analysis. "
                                    + "messId={}, periodDays={}, "
                                    + "periodStart={}, periodEnd={}",
                            messId,
                            period.periodDays(),
                            period.currentStart(),
                            period.currentEnd()
                    );

                    boolean successful = runService.analyzeMess(
                            messId,
                            period.currentStart(),
                            period.currentEnd(),
                            period.previousStart(),
                            period.previousEnd()
                    );

                    if (!successful) {
                        log.warn(
                                "Menu intelligence analysis unsuccessful "
                                        + "for messId={}",
                                messId
                        );
                    }

                } catch (RuntimeException exception) {
                    log.error(
                            "Could not process menu intelligence for "
                                    + "messId={}. failureType={}",
                            messId,
                            exception.getClass().getSimpleName()
                    );
                }
            }

            log.info(
                    "Menu intelligence analysis cycle finished. messCount={}",
                    messes.size()
            );

        } catch (RuntimeException exception) {
            log.error(
                    "Menu intelligence scheduler cycle failed. failureType={}",
                    exception.getClass().getSimpleName()
            );

        } finally {
            analysisRunning.set(false);
        }
    }
}
