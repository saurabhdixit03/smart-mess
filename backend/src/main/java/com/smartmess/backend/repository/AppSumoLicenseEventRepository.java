package com.smartmess.backend.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.smartmess.backend.entity.AppSumoLicenseEvent;
import com.smartmess.backend.enums.LicenseEventProcessingStatus;
import com.smartmess.backend.enums.LicenseEventType;

public interface AppSumoLicenseEventRepository
        extends JpaRepository<AppSumoLicenseEvent, Long> {

    /*
     * The idempotency lookup.
     *
     * The unique constraint on
     * (license_key_record_id, event_type, event_created_at) makes a
     * duplicate delivery fail on insert rather than being applied
     * twice.
     */
    Optional<AppSumoLicenseEvent> findByLicenseKeyRecord_AppSumoLicenseKeyIdAndEventTypeAndEventCreatedAt(
            Long licenseKeyRecordId,
            LicenseEventType eventType,
            Long eventCreatedAt
    );

    /*
     * The event history of one license key, oldest first.
     */
    List<AppSumoLicenseEvent> findByLicenseKeyRecord_AppSumoLicenseKeyIdOrderByEventCreatedAtAsc(
            Long licenseKeyRecordId
    );

    long countByProcessingStatus(LicenseEventProcessingStatus processingStatus);

    /*
     * The idempotency lookup by exact body fingerprint.
     *
     * A retry carries an identical raw body, so it produces an
     * identical fingerprint. This lookup covers events that are not
     * yet linked to a key record, where the key scoped constraint
     * cannot help.
     */
    Optional<AppSumoLicenseEvent> findByPayloadFingerprint(
            String payloadFingerprint
    );

    boolean existsByPayloadFingerprint(String payloadFingerprint);
}
