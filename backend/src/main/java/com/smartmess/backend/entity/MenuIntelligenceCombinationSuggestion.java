package com.smartmess.backend.entity;

import java.time.LocalDate;

import com.smartmess.backend.common.BaseEntity;
import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.enums.SuggestionPriority;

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

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One AI suggestion about a canonical menu combination.
 *
 * <p>A primary combination is the pair of Sabji dishes served
 * together. The pair identity is based on dish IDs and is
 * independent of the slot order, and Lunch and Dinner are always
 * analysed separately.
 *
 * <p>The two primary dish IDs and names are stored in CANONICAL
 * SORTED ORDER, which is the same order used by the combination
 * signature. The canonical order is NOT the original Sabji slot
 * order. The original slot roles, and the full menu composition
 * including the supporting dishes, are preserved separately in the
 * dish snapshot.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(
        name = "menu_intelligence_combination_suggestions",
        indexes = {
                @Index(
                        name = "idx_intelligence_combination_mess_created",
                        columnList = "mess_id, created_at"
                ),
                @Index(
                        name = "idx_intelligence_combination_mess_run",
                        columnList = "mess_id, analysis_run_id"
                )
        }
)
public class MenuIntelligenceCombinationSuggestion extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "combination_suggestion_id")
    private Long combinationSuggestionId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mess_id", nullable = false)
    private Mess mess;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "analysis_run_id", nullable = false)
    private MenuIntelligenceAnalysisRun analysisRun;

    /*
     * The canonical combination signature, for example
     * "LUNCH|12|34". It identifies the pair independently of the
     * slot order and keeps Lunch and Dinner separate.
     */
    @Column(name = "combination_signature", nullable = false, length = 64)
    private String combinationSignature;

    /*
     * The meal session this combination belongs to. Lunch and
     * Dinner are always analysed separately.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "meal_session", nullable = false, length = 20)
    private MealSession mealSession;

    /*
     * The primary Sabji pair in CANONICAL SORTED ORDER. The lower
     * dish ID is always the first one, regardless of which Sabji
     * slot it was served in.
     */
    @Column(name = "sabji_one_dish_id", nullable = false)
    private Long sabjiOneDishId;

    @Column(name = "sabji_one_dish_name", nullable = false, length = 100)
    private String sabjiOneDishName;

    @Column(name = "sabji_two_dish_id", nullable = false)
    private Long sabjiTwoDishId;

    @Column(name = "sabji_two_dish_name", nullable = false, length = 100)
    private String sabjiTwoDishName;

    /*
     * A JSON snapshot of the full menu composition and the original
     * slot roles, where they were available. The snapshot contains
     * the dish IDs, names and slot information.
     *
     * The snapshot protects a persisted suggestion from a later dish
     * rename, and it preserves the original Sabji 1 and Sabji 2 slot
     * roles, which are not the same as the canonical sorted order.
     */
    @Column(name = "dish_snapshot", nullable = false, columnDefinition = "TEXT")
    private String dishSnapshot;

    @Column(name = "observation", nullable = false, length = 1000)
    private String observation;

    @Column(name = "recommendation", nullable = false, length = 1500)
    private String recommendation;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 10)
    private SuggestionPriority priority;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;
}
