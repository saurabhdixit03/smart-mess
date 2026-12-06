package com.smartmess.backend.service.intelligence.combination;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.smartmess.backend.repository.DishFeedbackRatingRepository;
import com.smartmess.backend.repository.MealFeedbackRepository;
import com.smartmess.backend.repository.projection.CombinationCommentProjection;
import com.smartmess.backend.repository.projection.CombinationObservationProjection;

/**
 * Calculates the read-side analytical data of menu combinations.
 *
 * <p>The analytical semantics are identical to the ones used for the
 * AI context, because this service reuses the same calculator. A
 * derived combination rating is always the mean of the two primary
 * Sabji ratings within a single feedback submission, and the counts
 * are always distinct counts.
 *
 * <p>The data is read directly from the stored feedback records, so
 * the historical statistics are independent of the saved AI analysis
 * period and of whether an AI analysis was ever run.
 */
@Component
public class MenuCombinationAnalyticsService {

    private final DishFeedbackRatingRepository dishFeedbackRatingRepository;
    private final MealFeedbackRepository mealFeedbackRepository;
    private final MenuCombinationCalculator menuCombinationCalculator;

    public MenuCombinationAnalyticsService(
            DishFeedbackRatingRepository dishFeedbackRatingRepository,
            MealFeedbackRepository mealFeedbackRepository,
            MenuCombinationCalculator menuCombinationCalculator) {

        this.dishFeedbackRatingRepository = dishFeedbackRatingRepository;
        this.mealFeedbackRepository = mealFeedbackRepository;
        this.menuCombinationCalculator = menuCombinationCalculator;
    }

    /**
     * Calculates the combination statistics of one window.
     *
     * @param messId    the mess being analysed
     * @param startDate the first day of the window
     * @param endDate   the last day of the window
     * @return one summary per canonical combination
     */
    @Transactional(readOnly = true)
    public List<MenuCombinationSummary> calculateStatistics(
            Long messId,
            LocalDate startDate,
            LocalDate endDate) {

        return menuCombinationCalculator.calculate(
                readObservations(messId, startDate, endDate),
                readComments(messId, startDate, endDate)
        );
    }

    /**
     * Aggregates the combination history into monthly buckets.
     *
     * <p>Only months that actually contain data are returned. A month
     * without data is omitted rather than reported with a zero value.
     *
     * <p>The observations are grouped by their menu month first, and
     * each month is then aggregated with exactly the same calculator,
     * so the paired-rating semantics and the distinct counts are
     * identical to every other calculation.
     *
     * @param messId    the mess being analysed
     * @param startDate the first day of the window
     * @param endDate   the last day of the window
     * @return the monthly buckets, ordered by month
     */
    @Transactional(readOnly = true)
    public List<MonthlyCombinationSummary> calculateHistory(
            Long messId,
            LocalDate startDate,
            LocalDate endDate) {

        List<CombinationObservationProjection> projections =
                dishFeedbackRatingRepository.getCombinationObservations(
                        messId,
                        startDate,
                        endDate
                );

        /*
         * The projections carry the menu date, so the grouping happens
         * before the observations are mapped into the calculator's
         * records.
         */
        Map<YearMonth, List<CombinationObservationProjection>> byMonth =
                new LinkedHashMap<>();

        for (CombinationObservationProjection projection : projections) {

            if (projection.getMenuDate() == null) {
                continue;
            }

            byMonth.computeIfAbsent(
                    YearMonth.from(projection.getMenuDate()),
                    ignored -> new ArrayList<>()
            ).add(projection);
        }

        List<MonthlyCombinationSummary> result = new ArrayList<>();

        for (Map.Entry<YearMonth, List<CombinationObservationProjection>> entry
                : byMonth.entrySet()) {

            /*
             * The comments are not needed for the history buckets.
             * The ratings and the counts are the evidence.
             */
            List<MenuCombinationSummary> summaries =
                    menuCombinationCalculator.calculate(
                            toObservations(entry.getValue()),
                            List.of()
                    );

            for (MenuCombinationSummary summary : summaries) {

                result.add(new MonthlyCombinationSummary(
                        summary.combinationKey(),
                        summary.mealSession(),
                        entry.getKey(),
                        summary.menuOccurrences(),
                        summary.feedbackSubmissions(),
                        summary.derivedRatingCount(),
                        summary.derivedAverageRating(),
                        summary.oneStarCount(),
                        summary.twoStarCount(),
                        summary.threeStarCount(),
                        summary.fourStarCount(),
                        summary.fiveStarCount()
                ));
            }
        }

        return List.copyOf(result);
    }

    /**
     * Reads the combination observations of one window.
     */
    public List<CombinationObservation> readObservations(
            Long messId,
            LocalDate startDate,
            LocalDate endDate) {

        return toObservations(
                dishFeedbackRatingRepository.getCombinationObservations(
                        messId,
                        startDate,
                        endDate
                )
        );
    }

    /**
     * Reads the combination comments of one window.
     */
    public List<CombinationComment> readComments(
            Long messId,
            LocalDate startDate,
            LocalDate endDate) {

        List<CombinationCommentProjection> projections =
                mealFeedbackRepository.getCombinationComments(
                        messId,
                        startDate,
                        endDate
                );

        return projections.stream()
                .map(projection -> new CombinationComment(
                        projection.getMealFeedbackId(),
                        projection.getMenuId(),
                        projection.getMealSession(),
                        projection.getCustomerId(),
                        projection.getCommentedDishId(),
                        projection.getComment()
                ))
                .toList();
    }

    private List<CombinationObservation> toObservations(
            List<CombinationObservationProjection> projections) {

        return projections.stream()
                .map(projection -> new CombinationObservation(
                        projection.getMealFeedbackId(),
                        projection.getMenuId(),
                        projection.getMealSession(),
                        projection.getCustomerId(),
                        projection.getMealOption(),
                        projection.getDishId(),
                        projection.getRating(),
                        projection.getSabjiOneDishId(),
                        projection.getSabjiOneDishName(),
                        projection.getSabjiTwoDishId(),
                        projection.getSabjiTwoDishName(),
                        projection.getDalDishId(),
                        projection.getDalDishName(),
                        projection.getRiceDishId(),
                        projection.getRiceDishName(),
                        projection.getSweetDishId(),
                        projection.getSweetDishName()
                ))
                .toList();
    }
}
