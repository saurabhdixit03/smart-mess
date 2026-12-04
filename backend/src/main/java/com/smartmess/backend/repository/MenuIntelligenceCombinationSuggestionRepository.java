package com.smartmess.backend.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.smartmess.backend.entity.MenuIntelligenceCombinationSuggestion;

public interface MenuIntelligenceCombinationSuggestionRepository
        extends JpaRepository<
                MenuIntelligenceCombinationSuggestion,
                Long> {

    List<MenuIntelligenceCombinationSuggestion>
            findAllByMess_MessIdOrderByCreatedAtDesc(Long messId);

    /**
     * Deletes the combination suggestions of one analysis run.
     *
     * This is required when a run is reused, so that suggestions from
     * a previous attempt never survive into the new one.
     */
    void deleteAllByAnalysisRun_AnalysisRunId(Long analysisRunId);
}
