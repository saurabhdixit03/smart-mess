package com.smartmess.backend.scheduler;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.smartmess.backend.service.AppSumoOAuthStateService;

/**
 * Clears the staged licence of an expired AppSumo linking flow.
 *
 * <p>A flow that expires can no longer be confirmed, because the
 * confirmation rejects a flow that is past its expiry. The staged
 * licence is therefore of no further use, and it is cleared so that
 * the encrypted key does not sit on disk for longer than it has to.
 *
 * <p>The staged lookup hash is cleared as well. It holds a value only
 * while a flow is actionable, which keeps its occupancy bounded and
 * stops a stale row from blocking a later attempt.
 *
 * <p>Correctness does not depend on this sweep. The confirmation
 * rejects an expired flow whether or not the sweep has run. The sweep
 * only bounds how long the staged material is retained.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(
        prefix = "app.appsumo",
        name = "enabled",
        havingValue = "true"
)
public class AppSumoOAuthStagingSweepScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    AppSumoOAuthStagingSweepScheduler.class
            );

    /*
     * The number of flows one cycle clears.
     */
    private static final int MAX_FLOWS_PER_CYCLE = 200;

    private final AppSumoOAuthStateService stateService;

    private volatile boolean applicationReady;

    public AppSumoOAuthStagingSweepScheduler(
            AppSumoOAuthStateService stateService) {

        this.stateService = stateService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        applicationReady = true;
    }

    @Scheduled(
            fixedDelayString =
                    "${app.appsumo.staging-sweep-minutes:60}m",
            initialDelayString =
                    "${app.appsumo.staging-sweep-minutes:60}m"
    )
    public void clearExpiredStagedFlows() {

        if (!applicationReady) {
            return;
        }

        try {
            clearExpiredFlows();

        } catch (RuntimeException exception) {
            log.warn(
                    "The AppSumo OAuth staging sweep could not "
                            + "complete this cycle.",
                    exception
            );
        }
    }

    /**
     * Clears the staged material of the flows that have expired.
     */
    public void clearExpiredFlows() {

        int cleared = stateService.clearExpiredStagedFlows();

        if (cleared > 0) {
            log.info(
                    "Cleared {} expired AppSumo OAuth flow(s).",
                    cleared
            );
        }
    }
}
