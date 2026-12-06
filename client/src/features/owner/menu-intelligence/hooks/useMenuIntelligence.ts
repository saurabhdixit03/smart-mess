import {
  useCallback,
  useEffect,
  useRef,
  useState,
} from "react";

import { settingsApi } from "@/features/owner/settings/api";

import { menuIntelligenceApi } from "../api";

import { resolveSavedAnalysisPeriod } from "../utils";

import type {
  DishIntelligence,
  MenuIntelligenceCategoryStatusResponse,
  MenuIntelligenceOverview,
} from "../types";

type MenuIntelligenceState = {
  dishes: DishIntelligence[];
  overview: MenuIntelligenceOverview | null;
  categoryStatuses: MenuIntelligenceCategoryStatusResponse | null;
  savedAnalysisPeriodDays: number | null;
  loading: boolean;
  error: string | null;
};

const initialState: MenuIntelligenceState = {
  dishes: [],
  overview: null,
  categoryStatuses: null,
  savedAnalysisPeriodDays: null,
  loading: true,
  error: null,
};

export function useMenuIntelligence() {
  const requestVersionRef = useRef(0);

  const [state, setState] =
    useState<MenuIntelligenceState>(initialState);

  const [analyzing, setAnalyzing] = useState(false);

  const loadMenuIntelligence = useCallback(
    (): Promise<void> => {
      const version = ++requestVersionRef.current;

      /*
       * The saved analysis period is loaded alongside the
       * intelligence data. A failure to read the settings never
       * hides the intelligence data, so it is settled separately.
       */
      const settingsRequest = settingsApi
        .getSettings()
        .then((response) => {
          if (version !== requestVersionRef.current) {
            return null;
          }

          return resolveSavedAnalysisPeriod(
            response.data.analysisPeriodDays
          );
        })
        .catch(() => null);

      return Promise.all([
        menuIntelligenceApi.getDishes(),
        menuIntelligenceApi.getOverview(),
        menuIntelligenceApi.getCategoryStatuses(),
        settingsRequest,
      ])
        .then(
          ([
            dishes,
            overview,
            categoryStatuses,
            savedAnalysisPeriodDays,
          ]) => {
            if (version !== requestVersionRef.current) {
              return;
            }

            setState({
              dishes,
              overview,
              categoryStatuses,
              savedAnalysisPeriodDays,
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
                : "Unable to load menu intelligence. Please try again.",
          });
        });
    },
    []
  );

  const refresh = useCallback((): Promise<void> => {
    setState((previous) => ({
      ...previous,
      loading: true,
      error: null,
    }));

    return loadMenuIntelligence();
  }, [loadMenuIntelligence]);

  /**
   * Runs a menu intelligence analysis.
   *
   * The period days are a one-time override. They are never
   * persisted as the saved owner preference. Calling this without a
   * period uses the saved preference.
   */
  const analyze = useCallback(
    async (periodDays?: number): Promise<void> => {
      setAnalyzing(true);
      setState((previous) => ({
        ...previous,
        error: null,
      }));

      try {
        await menuIntelligenceApi.analyzeMenuIntelligence(
          periodDays
        );
        await refresh();
      } catch (error: unknown) {
        setState((previous) => ({
          ...previous,
          error:
            error instanceof Error
              ? error.message
              : "Unable to generate AI menu intelligence. Please try again.",
        }));

        throw error;
      } finally {
        setAnalyzing(false);
      }
    },
    [refresh]
  );

  useEffect(() => {
    void loadMenuIntelligence();

    return () => {
      requestVersionRef.current += 1;
    };
  }, [loadMenuIntelligence]);

  return {
    dishes: state.dishes,
    overview: state.overview,
    categoryStatuses: state.categoryStatuses,
    savedAnalysisPeriodDays: state.savedAnalysisPeriodDays,
    loading: state.loading,
    error: state.error,
    analyzing,
    analyze,
    refresh,
  };
}
