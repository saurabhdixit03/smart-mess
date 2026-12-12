package com.smartmess.backend.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.enums.LicenseProvider;

public interface MessLicenseRepository
        extends JpaRepository<MessLicense, Long> {

    /*
     * The mess_id unique constraint guarantees at most one licence
     * per Mess.
     */
    Optional<MessLicense> findByMess_MessId(Long messId);

    Optional<MessLicense> findByMess_MessIdAndProvider(
            Long messId,
            LicenseProvider provider
    );

    boolean existsByMess_MessId(Long messId);
}
