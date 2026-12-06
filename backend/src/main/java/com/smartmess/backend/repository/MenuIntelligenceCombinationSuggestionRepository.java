package com.smartmess.backend.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    /**
     * Retrieves the combination suggestions of the latest successful
     * analysis run for a particular mess.
     *
     * A newer failed or insufficient-data run does not hide the
     * suggestions of the last successful run.
     *
     * An empty successful run correctly returns an empty list,
     * rather than displaying suggestions from an older run.
     */
    @Query("""
            SELECT suggestion
            FROM MenuIntelligenceCombinationSuggestion suggestion
            WHERE suggestion.mess.messId = :messId
              AND suggestion.analysisRun.analysisRunId = (
                  SELECT MAX(run.analysisRunId)
                  FROM MenuIntelligenceAnalysisRun run
                  WHERE run.mess.messId = :messId
                    AND run.status = com.smartmess.backend.enums.AnalysisRunStatus.SUCCESS
              )
            ORDER BY
                CASE suggestion.priority
                    WHEN com.smartmess.backend.enums.SuggestionPriority.HIGH THEN 1
                    WHEN com.smartmess.backend.enums.SuggestionPriority.MEDIUM THEN 2
                    WHEN com.smartmess.backend.enums.SuggestionPriority.LOW THEN 3
                END,
                suggestion.createdAt DESC
            """)
    List<MenuIntelligenceCombinationSuggestion>
            findLatestSuggestionsByMessId(@Param("messId") Long messId);
}
