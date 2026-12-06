import {
  useCallback,
  useEffect,
  useRef,
  useState,
} from "react";

import { menuIntelligenceApi } from "../api";

import type {
  HistoryMonths,
  MealSessionFilter,
  MenuCombinationComparison,
  MenuCombinationHistory,
  MenuCombinationStatistics,
  MenuCombinationSuggestion,
} from "../types";

type CombinationIntelligenceState = {
  suggestions: MenuCombinationSuggestion[];
  statistics: MenuCombinationStatistics[];
  history: MenuCombinationHistory[];
  comparison: MenuCombinationComparison[];
  loading: boolean;
  error: string | null;
};

const initialState: CombinationIntelligenceState = {
  suggestions: [],
  statistics: [],
  history: [],
  comparison: [],
  loading: true,
  error: null,
};

/**
 * Loads the menu combination intelligence data for one filter.
 *
 * Every request carries a version number, so a response that arrives
 * after the filter changed is discarded instead of overwriting the
 * data of the current filter.
 */
export function useCombinationIntelligence(
  mealSession: MealSessionFilter,
  months: HistoryMonths
) {
  const requestVersionRef = useRef(0);

  const [state, setState] =
    useState<CombinationIntelligenceState>(initialState);

  const loadCombinationIntelligence =
    useCallback((): Promise<void> => {
      const version = ++requestVersionRef.current;

      return Promise.all([
        menuIntelligenceApi.getCombinationSuggestions(mealSession),
        menuIntelligenceApi.getCombinationStatistics(
          mealSession,
          months
        ),
        menuIntelligenceApi.getCombinationHistory(mealSession, months),
        menuIntelligenceApi.getCombinationComparison(mealSession),
      ])
        .then(
          ([
            suggestions,
            statistics,
            history,
            comparison,
          ]) => {
            if (version !== requestVersionRef.current) {
              return;
            }

            setState({
              suggestions,
              statistics,
              history,
              comparison,
              loading: false,
              error: null,
            });
          }
        )
        .catch((error: unknown) => {
          if (version !== requestVersionRef.current) {
            return;
          }

          setState({
            ...initialState,
            loading: false,
            error:
              error instanceof Error
                ? error.message
                : "Unable to load menu combination intelligence. Please try again.",
          });
        });
    }, [mealSession, months]);

  useEffect(() => {
    void loadCombinationIntelligence();

    return () => {
      requestVersionRef.current += 1;
    };
  }, [loadCombinationIntelligence]);

  const refresh = useCallback((): Promise<void> => {
    setState((previous) => ({
      ...previous,
      loading: true,
      error: null,
    }));

    return loadCombinationIntelligence();
  }, [loadCombinationIntelligence]);

  return {
    ...state,
    refresh,
  };
}
