import { describe, expect, it } from "vitest";

import {
  buildCombinationSelectorOptions,
  getSuggestionKey,
} from "./combinationSelection";

import type { MenuCombinationSuggestion } from "../types";

function buildSuggestion(
  overrides: Partial<MenuCombinationSuggestion>
): MenuCombinationSuggestion {
  return {
    combinationSignature: "LUNCH|1|2",
    mealSession: "LUNCH",
    sabjiOneDishId: 1,
    sabjiOneDishName: "Mix Veg",
    sabjiTwoDishId: 2,
    sabjiTwoDishName: "Paneer Bhurji",
    originalSlots: null,
    observation: "The feedback of this pairing is mixed.",
    recommendation: "Balance the preparation of both dishes.",
    priority: "MEDIUM",
    periodStart: "2026-11-28",
    periodEnd: "2026-12-04",
    dishSnapshot: "{}",
    ...overrides,
  };
}

describe("getSuggestionKey", () => {
  it("combines the signature and the session", () => {
    expect(getSuggestionKey(buildSuggestion({}))).toBe(
      "LUNCH|1|2|LUNCH"
    );
  });

  it("keeps the lunch and the dinner subject apart", () => {
    const lunch = getSuggestionKey(buildSuggestion({}));
    const dinner = getSuggestionKey(
      buildSuggestion({ mealSession: "DINNER" })
    );

    expect(lunch).not.toBe(dinner);
  });
});

describe("buildCombinationSelectorOptions", () => {
  it("labels every option with its name and session", () => {
    const options = buildCombinationSelectorOptions([
      buildSuggestion({}),
      buildSuggestion({
        combinationSignature: "DINNER|3|4",
        mealSession: "DINNER",
        sabjiOneDishId: 3,
        sabjiOneDishName: "Aloo Gobi",
        sabjiTwoDishId: 4,
        sabjiTwoDishName: "Cabbage Peas",
      }),
    ]);

    expect(options).toHaveLength(2);
    expect(options[0].label).toBe(
      "Mix Veg + Paneer Bhurji · Lunch"
    );
    expect(options[1].label).toBe(
      "Aloo Gobi + Cabbage Peas · Dinner"
    );
  });

  it("uses the suggestion key as the option value", () => {
    const options = buildCombinationSelectorOptions([
      buildSuggestion({}),
    ]);

    expect(options[0].value).toBe(getSuggestionKey(
      buildSuggestion({})
    ));
  });

  it("returns no options without any suggestion", () => {
    expect(buildCombinationSelectorOptions([])).toEqual([]);
  });
});
