package com.smartmess.backend.scheduler;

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

import com.smartmess.backend.entity.AppSumoUnmatchedLicenseKey;
import com.smartmess.backend.repository.AppSumoUnmatchedLicenseKeyRepository;
import com.smartmess.backend.service.AppSumoLicenseReconciliationService;

/**
 * Retries the reconciliation of an unmatched license key.
 *
 * <p>A reconciliation is normally attempted right after the
 * transaction that produced the unmatched watermark has committed. The
 * attempt is in-process, so it is lost if the application stops
 * between the commit and the attempt.
 *
 * <p>This sweep is the durable net. An unmatched record whose
 * reconciliation has not happened yet is exactly the work that is
 * outstanding, so the sweep drives the same reconciliation service
 * over those records. The service is idempotent, so a record that was
 * already reconciled is skipped.
 *
 * <p>This is not a second reconciliation mechanism. It is a retry
 * driver for the one reconciliation service, and it never changes a
 * watermark itself.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(
        prefix = "app.appsumo",
        name = "enabled",
        havingValue = "true"
)
public class AppSumoLicenseReconciliationScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    AppSumoLicenseReconciliationScheduler.class
            );

    /*
     * The number of records one cycle reconciles.
     *
     * <p>The bound keeps one cycle from holding locks for a long
     * time. The remaining records are picked up by the next cycle.
     */
    private static final int MAX_RECORDS_PER_CYCLE = 200;

    private final AppSumoUnmatchedLicenseKeyRepository unmatchedRepository;

    private final AppSumoLicenseReconciliationService reconciliationService;

    private volatile boolean applicationReady;

    public AppSumoLicenseReconciliationScheduler(
            AppSumoUnmatchedLicenseKeyRepository unmatchedRepository,
            AppSumoLicenseReconciliationService reconciliationService) {

        this.unmatchedRepository = unmatchedRepository;
        this.reconciliationService = reconciliationService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        applicationReady = true;
    }

    @Scheduled(
            fixedDelayString =
                    "${app.appsumo.reconciliation-sweep-minutes:5}m",
            initialDelayString =
                    "${app.appsumo.reconciliation-sweep-minutes:5}m"
    )
    public void reconcileUnmatchedKeys() {

        if (!applicationReady) {
            return;
        }

        try {
            reconcileOutstandingKeys();

        } catch (RuntimeException exception) {
            log.warn(
                    "The AppSumo license key reconciliation sweep "
                            + "could not complete this cycle.",
                    exception
            );
        }
    }

    /**
     * Reconciles the unmatched records that are still outstanding.
     *
     * <p>The records are read first and reconciled one at a time, so
     * that the sweep holds no lock while it waits for the
     * reconciliation service to open its own transaction.
     */
    @Transactional(readOnly = true)
    public void reconcileOutstandingKeys() {

        List<AppSumoUnmatchedLicenseKey> outstanding =
                unmatchedRepository.findByReconciledAtIsNull();

        if (outstanding.isEmpty()) {
            return;
        }

        int reconciled = 0;

        for (AppSumoUnmatchedLicenseKey record : outstanding) {

            if (reconciled >= MAX_RECORDS_PER_CYCLE) {
                break;
            }

            String lookupHash = record.getKeyLookupHash();

            if (lookupHash == null || lookupHash.isBlank()) {
                continue;
            }

            try {
                if (reconciliationService.reconcileIfLinked(
                        lookupHash)) {

                    reconciled++;
                }

            } catch (RuntimeException exception) {
                /*
                 * One record must not stop the cycle. The record stays
                 * outstanding and is retried by the next cycle.
                 */
                log.warn(
                        "An unmatched AppSumo license key could not be "
                                + "reconciled in this cycle.",
                        exception
                );
            }
        }

        if (reconciled > 0) {
            log.info(
                    "Reconciled {} unmatched AppSumo license key(s).",
                    reconciled
            );
        }
    }
}
