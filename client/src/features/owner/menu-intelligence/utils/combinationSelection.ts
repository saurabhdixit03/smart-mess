import {
  formatMealSession,
  formatSuggestionCombinationName,
} from "./combinationFormat";

import type { MenuCombinationSuggestion } from "../types";

/**
 * The identifier of one suggestion.
 *
 * The combination signature and the meal session together identify
 * one suggestion, because the same pair is a separate subject in the
 * lunch and in the dinner session.
 */
export function getSuggestionKey(
  suggestion: MenuCombinationSuggestion
): string {
  return `${suggestion.combinationSignature}|${suggestion.mealSession}`;
}

/**
 * The options of the combination selector.
 *
 * The label of an option names the combination and its session, so
 * the owner can tell the lunch and the dinner subject of the same
 * pair apart.
 */
export function buildCombinationSelectorOptions(
  suggestions: MenuCombinationSuggestion[]
): { value: string; label: string }[] {
  return suggestions.map((suggestion) => ({
    value: getSuggestionKey(suggestion),
    label: `${formatSuggestionCombinationName(
      suggestion
    )} · ${formatMealSession(suggestion.mealSession)}`,
  }));
}
