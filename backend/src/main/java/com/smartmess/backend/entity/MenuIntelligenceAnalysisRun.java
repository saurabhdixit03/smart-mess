package com.smartmess.backend.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.smartmess.backend.common.BaseEntity;
import com.smartmess.backend.enums.AnalysisRunStatus;
import com.smartmess.backend.enums.IntelligenceCategoryStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(
        name = "menu_intelligence_analysis_runs",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_intelligence_run_mess_period",
                        columnNames = {
                                "mess_id",
                                "period_start",
                                "period_end"
                        }
                )
        },
        indexes = {
                @Index(
                        name = "idx_intelligence_runs_mess_status_period",
                        columnList = "mess_id, status, period_end"
                )
        }
)
public class MenuIntelligenceAnalysisRun extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "analysis_run_id")
    private Long analysisRunId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mess_id", nullable = false)
    private Mess mess;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AnalysisRunStatus status;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "suggestion_count", nullable = false)
    private int suggestionCount = 0;

    /*
     * Per-category outcomes.
     *
     * These columns are nullable so that they can be added to an
     * existing table without a destructive constraint change. Analysis
     * runs created before per-category statuses were recorded keep a
     * null value, which is read as NOT_EVALUATED.
     *
     * The three category status fields use native MySQL ENUM mapping
     * through @Enumerated(EnumType.STRING), which is the convention
     * used by every enum column in this schema. The length attribute
     * is not the storage type for a mapped enum; MySQL derives the
     * allowed values from the Java enum constants.
     *
     * Adding a new category status therefore requires updating the
     * Java enum and the database schema together. The schema update
     * is applied when the application starts, so the column always
     * accepts the new value before it can be written.
     */

    @Enumerated(EnumType.STRING)
    @Column(name = "dish_intelligence_status", length = 20)
    private IntelligenceCategoryStatus dishIntelligenceStatus;

    @Column(name = "dish_intelligence_skip_reason", length = 64)
    private String dishIntelligenceSkipReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "overall_meal_intelligence_status", length = 20)
    private IntelligenceCategoryStatus overallMealIntelligenceStatus;

    @Column(name = "overall_meal_intelligence_skip_reason", length = 64)
    private String overallMealIntelligenceSkipReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "menu_combination_intelligence_status", length = 20)
    private IntelligenceCategoryStatus menuCombinationIntelligenceStatus;

    @Column(name = "menu_combination_intelligence_skip_reason", length = 64)
    private String menuCombinationIntelligenceSkipReason;
}