package com.smartmess.backend.service.intelligence.combination;

/**
 * Deterministic performance classification for a menu combination.
 *
 * The classification combines the derived average combination rating
 * with the rating consistency of the observed evidence.
 */
public enum PerformanceClassification {

    /**
     * Consistently well received across the observed servings.
     */
    CONSISTENTLY_POPULAR,

    /**
     * Well received on average, but the observed ratings disagree.
     */
    GENERALLY_POPULAR_BUT_INCONSISTENT,

    /**
     * Consistently poorly received across the observed servings.
     */
    CONSISTENTLY_POOR,

    /**
     * The evidence does not support a reliable conclusion.
     */
    MIXED_OR_INCONCLUSIVE
}
