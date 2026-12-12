package com.smartmess.backend.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.smartmess.backend.entity.AppSumoOAuthState;

public interface AppSumoOAuthStateRepository
        extends JpaRepository<AppSumoOAuthState, Long> {

    /*
     * The redemption lookup.
     *
     * Only the hash of the state value is stored, so the caller must
     * hash the presented value before querying.
     */
    Optional<AppSumoOAuthState> findByStateHash(String stateHash);

    boolean existsByStateHash(String stateHash);
}
