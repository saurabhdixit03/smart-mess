package com.smartmess.backend.service.intelligence.combination;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.smartmess.backend.enums.MealOption;
import com.smartmess.backend.service.intelligence.FeedbackCommentProcessor;
import com.smartmess.backend.service.intelligence.FeedbackCommentSanitizer;
import com.smartmess.backend.service.intelligence.ProcessedFeedbackComment;

/**
 * Calculates the deterministic analytical evidence for menu
 * combinations.
 *
 * <p>A primary combination is the pair of Sabji dishes served
 * together. The pair identity is based on dish IDs and is
 * independent of the slot order, and Lunch and Dinner are always
 * analysed separately.
 *
 * <p>All rating values produced here are DERIVED COMBINATION METRICS.
 * A derived combination rating is the mean of the two primary Sabji
 * dish ratings within a single feedback submission. It is not a
 * customer-submitted overall meal rating, and the application does
 * not collect such a rating.
 *
 * <p>Observation rows are never summed to derive counts. Menu
 * occurrences, feedback submissions and distinct customers are each
 * counted from distinct identifiers, because one feedback submission
 * produces one rating row per served dish.
 */
@Component
public class MenuCombinationCalculator {

    /**
     * Classification thresholds.
     *
     * These are initial named constants and can be tuned later.
     * They are deliberately not exposed as owner settings.
     */
    public static final double POPULAR_AVERAGE_THRESHOLD = 4.0;

    public static final double POOR_AVERAGE_THRESHOLD = 3.0;

    public static final double CONSISTENT_SCORE_THRESHOLD = 0.75;

    public static final double MODERATELY_CONSISTENT_THRESHOLD = 0.50;

    /**
     * The population standard deviation of a uniform distribution
     * over the rating scale 1 to 5. This is the theoretical maximum
     * spread and therefore the divisor used to normalize the
     * observed spread.
     */
    static final double MAX_POSSIBLE_STANDARD_DEVIATION = 2.0;

    /**
     * Minimum number of distinct menu occurrences before a
     * supporting dish variation is reported. This is a display rule
     * for supporting evidence only. It never affects the identity or
     * the eligibility of the primary combination.
     */
    static final long MIN_SUPPORTING_VARIATION_MENU_OCCURRENCES = 2;

    private final FeedbackCommentSanitizer feedbackCommentSanitizer;

    private final FeedbackCommentProcessor feedbackCommentProcessor;

    public MenuCombinationCalculator(
            FeedbackCommentSanitizer feedbackCommentSanitizer,
            FeedbackCommentProcessor feedbackCommentProcessor) {

        this.feedbackCommentSanitizer = feedbackCommentSanitizer;
        this.feedbackCommentProcessor = feedbackCommentProcessor;
    }

    /**
     * Groups the supplied observations into canonical menu
     * combinations and calculates the analytical evidence for each.
     *
     * @param observations dish rating observations for one mess
     * @param comments     customer comments for the same mess
     * @return one summary per canonical combination
     */
    public List<MenuCombinationSummary> calculate(
            List<CombinationObservation> observations,
            List<CombinationComment> comments) {

        if (observations == null || observations.isEmpty()) {
            return List.of();
        }

        Map<String, List<CombinationObservation>> grouped =
                groupByCombinationKey(observations);

        Map<String, List<CombinationComment>> commentsByKey =
                groupCommentsByCombinationKey(grouped, comments);

        List<MenuCombinationSummary> summaries = new ArrayList<>();

        for (Map.Entry<String, List<CombinationObservation>> entry
                : grouped.entrySet()) {

            summaries.add(
                    buildSummary(
                            entry.getKey(),
                            entry.getValue(),
                            commentsByKey.getOrDefault(
                                    entry.getKey(),
                                    List.of()
                            )
                    )
            );
        }

        summaries.sort(
                Comparator
                        .comparing(
                                MenuCombinationSummary::mealSession,
                                Comparator.nullsLast(
                                        Comparator.naturalOrder()
                                )
                        )
                        .thenComparing(
                                MenuCombinationSummary::combinationKey
                        )
        );

        return List.copyOf(summaries);
    }

    /**
     * Groups observations by their canonical combination key.
     *
     * Observations from menus without two available Sabji dishes are
     * excluded, so a single-Sabji combination is never created.
     */
    private Map<String, List<CombinationObservation>> groupByCombinationKey(
            List<CombinationObservation> observations) {

        Map<String, List<CombinationObservation>> grouped =
                new LinkedHashMap<>();

        for (CombinationObservation observation : observations) {

            if (observation == null
                    || !observation.hasCompleteSabjiPair()) {

                continue;
            }

            String key = observation.combinationKey();

            grouped.computeIfAbsent(
                    key,
                    ignored -> new ArrayList<>()
            ).add(observation);
        }

        return grouped;
    }

    /**
     * Attributes comments to the combination that owns their menu.
     *
     * A comment is only attributed when its menu was served as part
     * of the combination. Comments are deduplicated by feedback
     * submission so that one submission is never counted twice.
     */
    private Map<String, List<CombinationComment>> groupCommentsByCombinationKey(
            Map<String, List<CombinationObservation>> grouped,
            List<CombinationComment> comments) {

        Map<String, List<CombinationComment>> result =
                new LinkedHashMap<>();

        if (comments == null || comments.isEmpty()) {
            return result;
        }

        Map<Long, String> keyByMenuId = new HashMap<>();

        for (List<CombinationObservation> group : grouped.values()) {

            for (CombinationObservation observation : group) {

                keyByMenuId.putIfAbsent(
                        observation.menuId(),
                        observation.combinationKey()
                );
            }
        }

        Set<Long> seenFeedbackIds = new HashSet<>();

        for (CombinationComment comment : comments) {

            if (comment == null
                    || comment.mealFeedbackId() == null
                    || comment.menuId() == null) {

                continue;
            }

            /*
             * One feedback submission must not be counted more than
             * once even if it produced multiple analytical rows.
             */
            if (!seenFeedbackIds.add(comment.mealFeedbackId())) {
                continue;
            }

            String key = keyByMenuId.get(comment.menuId());

            if (key == null) {
                continue;
            }

            result.computeIfAbsent(
                    key,
                    ignored -> new ArrayList<>()
            ).add(comment);
        }

        return result;
    }

    private MenuCombinationSummary buildSummary(
            String combinationKey,
            List<CombinationObservation> group,
            List<CombinationComment> combinationComments) {

        CombinationObservation slotReference =
                findSlotReference(group);

        Set<Long> menuIds = new HashSet<>();
        Set<Long> feedbackIds = new HashSet<>();
        Set<Long> customerIds = new HashSet<>();

        Map<Long, Map<Long, Integer>> ratingsByFeedback =
                new LinkedHashMap<>();

        Map<MealOption, Set<Long>> feedbackIdsByMealOption =
                new EnumMap<>(MealOption.class);

        Map<String, Map<Long, Long>> supportingOccurrences =
                new LinkedHashMap<>();

        Set<Long> supportingMenuIds = new HashSet<>();

        for (CombinationObservation observation : group) {

            menuIds.add(observation.menuId());
            feedbackIds.add(observation.mealFeedbackId());
            customerIds.add(observation.customerId());

            ratingsByFeedback
                    .computeIfAbsent(
                            observation.mealFeedbackId(),
                            ignored -> new HashMap<>()
                    )
                    .putIfAbsent(
                            observation.dishId(),
                            observation.rating()
                    );

            if (observation.mealOption() != null) {

                feedbackIdsByMealOption
                        .computeIfAbsent(
                                observation.mealOption(),
                                ignored -> new HashSet<>()
                        )
                        .add(observation.mealFeedbackId());
            }
        }

        /*
         * Derived combination ratings are calculated from the two
         * primary Sabji ratings of each feedback submission.
         */
        List<Double> derivedRatings = new ArrayList<>();
        Map<MealOption, List<Double>> derivedRatingsByMealOption =
                new EnumMap<>(MealOption.class);

        for (Map.Entry<Long, Map<Long, Integer>> feedbackEntry
                : ratingsByFeedback.entrySet()) {

            Integer sabjiOneRating =
                    feedbackEntry.getValue().get(slotReference.sabjiOneDishId());

            Integer sabjiTwoRating =
                    feedbackEntry.getValue().get(slotReference.sabjiTwoDishId());

            if (sabjiOneRating == null || sabjiTwoRating == null) {
                continue;
            }

            double derived =
                    (sabjiOneRating + sabjiTwoRating) / 2.0;

            derivedRatings.add(derived);

            MealOption mealOption =
                    findMealOption(group, feedbackEntry.getKey());

            if (mealOption != null) {

                derivedRatingsByMealOption
                        .computeIfAbsent(
                                mealOption,
                                ignored -> new ArrayList<>()
                        )
                        .add(derived);
            }
        }

        Map<MealOption, Long> mealOptionBreakdown =
                new EnumMap<>(MealOption.class);

        for (Map.Entry<MealOption, Set<Long>> entry
                : feedbackIdsByMealOption.entrySet()) {

            mealOptionBreakdown.put(
                    entry.getKey(),
                    (long) entry.getValue().size()
            );
        }

        Double mealOptionAverageDifference =
                calculateMealOptionAverageDifference(
                        derivedRatingsByMealOption
                );

        return new MenuCombinationSummary(
                combinationKey,
                slotReference.mealSession(),
                slotReference.sabjiOneDishId(),
                slotReference.sabjiOneDishName(),
                slotReference.sabjiTwoDishId(),
                slotReference.sabjiTwoDishName(),
                menuIds.size(),
                feedbackIds.size(),
                customerIds.size(),
                derivedRatings.size(),
                calculateAverage(derivedRatings),
                countDerivedRatings(derivedRatings, 1, 1.5),
                countDerivedRatings(derivedRatings, 1.5, 2.5),
                countDerivedRatings(derivedRatings, 2.5, 3.5),
                countDerivedRatings(derivedRatings, 3.5, 4.5),
                countDerivedRatings(derivedRatings, 4.5, Double.MAX_VALUE),
                calculateConsistencyScore(derivedRatings),
                classify(derivedRatings),
                mealOptionBreakdown,
                mealOptionAverageDifference,
                buildSupportingDishVariations(group),
                extractOverallComments(combinationComments),
                extractPairDishComments(
                        combinationComments,
                        slotReference
                )
        );
    }

    /**
     * Selects the observation whose slot metadata is used for
     * display. The lowest menu ID is used so the result is
     * deterministic.
     */
    private CombinationObservation findSlotReference(
            List<CombinationObservation> group) {

        return group.stream()
                .min(
                        Comparator.comparing(
                                CombinationObservation::menuId
                        )
                )
                .orElseThrow();
    }

    private MealOption findMealOption(
            List<CombinationObservation> group,
            Long mealFeedbackId) {

        return group.stream()
                .filter(observation ->
                        observation.mealFeedbackId()
                                .equals(mealFeedbackId))
                .map(CombinationObservation::mealOption)
                .filter(mealOption -> mealOption != null)
                .findFirst()
                .orElse(null);
    }

    /**
     * Counts derived ratings inside the half-open interval.
     *
     * The five distribution buckets are mutually exclusive and
     * exhaustive across the full rating scale.
     */
    private long countDerivedRatings(
            List<Double> derivedRatings,
            double lowerInclusive,
            double upperExclusive) {

        return derivedRatings.stream()
                .filter(rating ->
                        rating >= lowerInclusive
                                && rating < upperExclusive)
                .count();
    }

    /**
     * Calculates the mean of the derived combination ratings.
     */
    private Double calculateAverage(List<Double> derivedRatings) {

        if (derivedRatings.isEmpty()) {
            return null;
        }

        double sum = derivedRatings.stream()
                .mapToDouble(Double::doubleValue)
                .sum();

        return sum / derivedRatings.size();
    }

    /**
     * Calculates the normalized rating spread.
     *
     * The value is 1.0 when every observed rating is identical and
     * approaches 0.0 when the ratings are maximally spread.
     *
     * <p>LIMITATIONS. This is a spread measure, not a confidence or
     * reliability score. It measures agreement between the observed
     * ratings and says nothing about how much evidence exists: two
     * identical ratings produce the same score as twenty identical
     * ratings. It is also sensitive to a single outlier and does not
     * explain why ratings differ. The distinct customer count is the
     * confidence indicator for a combination.
     *
     * @return the consistency score, or null when fewer than two
     *         derived ratings exist and the spread is undefined
     */
    static Double calculateConsistencyScore(
            List<Double> derivedRatings) {

        if (derivedRatings.size() < 2) {
            return null;
        }

        double mean = derivedRatings.stream()
                .mapToDouble(Double::doubleValue)
                .average()
                .orElse(0.0);

        double variance = derivedRatings.stream()
                .mapToDouble(rating ->
                        Math.pow(rating - mean, 2))
                .average()
                .orElse(0.0);

        double standardDeviation = Math.sqrt(variance);

        double score = 1.0 - (
                standardDeviation
                        / MAX_POSSIBLE_STANDARD_DEVIATION);

        return Math.max(0.0, Math.min(1.0, score));
    }

    /**
     * Classifies the observed performance deterministically.
     *
     * @return the classification, or null when the evidence is too
     *         thin to classify
     */
    static PerformanceClassification classify(
            List<Double> derivedRatings) {

        if (derivedRatings.isEmpty()) {
            return null;
        }

        Double average = calculateAverageStatic(derivedRatings);

        Double consistency = calculateConsistencyScore(derivedRatings);

        /*
         * The spread is undefined for a single observation, so no
         * consistent classification can be made.
         */
        if (consistency == null) {
            return null;
        }

        boolean consistent =
                consistency >= CONSISTENT_SCORE_THRESHOLD;

        if (average >= POPULAR_AVERAGE_THRESHOLD) {

            return consistent
                    ? PerformanceClassification.CONSISTENTLY_POPULAR
                    : PerformanceClassification
                            .GENERALLY_POPULAR_BUT_INCONSISTENT;
        }

        if (average < POOR_AVERAGE_THRESHOLD) {

            return consistent
                    ? PerformanceClassification.CONSISTENTLY_POOR
                    : PerformanceClassification.MIXED_OR_INCONCLUSIVE;
        }

        return PerformanceClassification.MIXED_OR_INCONCLUSIVE;
    }

    private static Double calculateAverageStatic(
            List<Double> derivedRatings) {

        double sum = derivedRatings.stream()
                .mapToDouble(Double::doubleValue)
                .sum();

        return sum / derivedRatings.size();
    }

    /**
     * Builds the supporting dish variations for the combination.
     *
     * Supporting dishes are secondary dimensions. A variation is only
     * reported when it was served in at least two distinct menu
     * instances of this combination.
     */
    private List<SupportingDishVariation> buildSupportingDishVariations(
            List<CombinationObservation> group) {

        Map<String, Map<Long, Long>> occurrencesBySlot =
                new LinkedHashMap<>();

        Map<String, Map<Long, String>> namesBySlot =
                new LinkedHashMap<>();

        /*
         * Supporting dish occurrences are counted from distinct menu
         * instances, never from observation rows. One menu produces one
         * row per rated dish, so counting rows would report a single
         * serving as several occurrences.
         */
        Map<String, Map<Long, Set<Long>>> menuIdsBySlotAndDish =
                new LinkedHashMap<>();

        Map<String, Map<Long, String>> namesBySlotAndDish =
                new LinkedHashMap<>();

        for (String slot : SUPPORTING_SLOTS) {

            Map<Long, Set<Long>> menuIdsByDish = new LinkedHashMap<>();
            Map<Long, String> namesByDish = new LinkedHashMap<>();

            for (CombinationObservation observation : group) {

                Long supportingDishId =
                        supportingDishId(slot, observation);

                if (supportingDishId == null) {
                    continue;
                }

                menuIdsByDish
                        .computeIfAbsent(
                                supportingDishId,
                                ignored -> new HashSet<>()
                        )
                        .add(observation.menuId());

                namesByDish.putIfAbsent(
                        supportingDishId,
                        supportingDishName(slot, observation)
                );
            }

            menuIdsBySlotAndDish.put(slot, menuIdsByDish);
            namesBySlotAndDish.put(slot, namesByDish);
        }

        List<SupportingDishVariation> variations = new ArrayList<>();

        for (String slot : SUPPORTING_SLOTS) {

            Map<Long, Set<Long>> menuIdsByDish =
                    menuIdsBySlotAndDish.get(slot);

            Map<Long, String> names =
                    namesBySlotAndDish.get(slot);

            Map<Long, Long> occurrences = new LinkedHashMap<>();

            menuIdsByDish.forEach((dishId, menuIds) ->
                    occurrences.put(dishId, (long) menuIds.size()));

            occurrencesBySlot.put(slot, occurrences);
            namesBySlot.put(slot, names);
        }

        for (String slot : SUPPORTING_SLOTS) {

            Map<Long, Long> occurrences = occurrencesBySlot.get(slot);
            Map<Long, String> names = namesBySlot.get(slot);

            occurrences.entrySet().stream()
                    .filter(entry ->
                            entry.getValue()
                                    >= MIN_SUPPORTING_VARIATION_MENU_OCCURRENCES)
                    .sorted(
                            Comparator
                                    .comparingLong(
                                            (Map.Entry<Long, Long> entry) ->
                                                    entry.getValue()
                                    )
                                    .reversed()
                                    .thenComparing(
                                            (Map.Entry<Long, Long> entry) ->
                                                    entry.getKey()
                                    )
                    )
                    .forEach(entry ->
                            variations.add(
                                    new SupportingDishVariation(
                                            slot,
                                            entry.getKey(),
                                            names.get(entry.getKey()),
                                            entry.getValue()
                                    )
                            ));
        }

        return List.copyOf(variations);
    }

    private List<ProcessedFeedbackComment> extractOverallComments(
            List<CombinationComment> combinationComments) {

        List<String> texts = combinationComments.stream()
                .filter(CombinationComment::isOverallComment)
                .map(CombinationComment::comment)
                .filter(text -> text != null && !text.isBlank())
                .toList();

        return sanitizeAndProcess(texts);
    }

    /**
     * Extracts the dish-specific comments that are about one of the
     * two primary Sabji dishes.
     *
     * A comment about a supporting dish such as Dal or Rice is not
     * attributed to the primary combination.
     */
    private List<ProcessedFeedbackComment> extractPairDishComments(
            List<CombinationComment> combinationComments,
            CombinationObservation slotReference) {

        Set<Long> pairDishIds = Set.of(
                slotReference.sabjiOneDishId(),
                slotReference.sabjiTwoDishId()
        );

        List<String> texts = combinationComments.stream()
                .filter(comment -> !comment.isOverallComment())
                .filter(comment ->
                        pairDishIds.contains(comment.commentedDishId()))
                .map(CombinationComment::comment)
                .filter(text -> text != null && !text.isBlank())
                .toList();

        return sanitizeAndProcess(texts);
    }

    private List<ProcessedFeedbackComment> sanitizeAndProcess(
            List<String> texts) {

        if (texts.isEmpty()) {
            return List.of();
        }

        return feedbackCommentSanitizer.sanitize(
                feedbackCommentProcessor.process(texts)
        );
    }

    /**
     * Calculates the difference between the HALF and FULL derived
     * average ratings when both meal options are evidenced.
     */
    private Double calculateMealOptionAverageDifference(
            Map<MealOption, List<Double>> derivedRatingsByMealOption) {

        List<Double> halfRatings =
                derivedRatingsByMealOption.get(MealOption.HALF);

        List<Double> fullRatings =
                derivedRatingsByMealOption.get(MealOption.FULL);

        if (halfRatings == null || fullRatings == null
                || halfRatings.size() < 2 || fullRatings.size() < 2) {

            return null;
        }

        return calculateAverage(halfRatings)
                - calculateAverage(fullRatings);
    }

    private Long supportingDishId(
            String slot,
            CombinationObservation observation) {

        return switch (slot) {

            case "DAL" -> observation.dalDishId();

            case "RICE" -> observation.riceDishId();

            case "SWEET" -> observation.sweetDishId();

            default -> null;
        };
    }

    private String supportingDishName(
            String slot,
            CombinationObservation observation) {

        return switch (slot) {

            case "DAL" -> observation.dalDishName();

            case "RICE" -> observation.riceDishName();

            case "SWEET" -> observation.sweetDishName();

            default -> null;
        };
    }

    /**
     * Supporting menu slots observed alongside the primary Sabji pair.
     */
    private static final List<String> SUPPORTING_SLOTS =
            List.of("DAL", "RICE", "SWEET");
}
