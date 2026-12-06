import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";

import CombinationSuggestionsList from "./CombinationSuggestionsList";
import DishAiInsightCard from "./DishAiInsightCard";

import type {
  DishIntelligence,
  MenuCombinationSuggestion,
} from "../types";

function buildDish(
  overrides: Partial<DishIntelligence>
): DishIntelligence {
  return {
    dishId: 6,
    dishName: "Baingan Masala",
    active: true,
    totalRatings: 23,
    averageRating: 3.2609,
    oneStarCount: 2,
    twoStarCount: 3,
    threeStarCount: 4,
    fourStarCount: 7,
    fiveStarCount: 7,
    totalComments: 5,
    aiSuggestion: {
      observation:
        "Feedback indicates the dish is not consistently enjoyable.",
      recommendation:
        "Re-evaluate the spice blend and preparation method.",
      priority: "HIGH",
    },
    ...overrides,
  };
}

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
    originalSlots: {
      sabjiOne: { dishId: 1, dishName: "Mix Veg" },
      sabjiTwo: { dishId: 2, dishName: "Paneer Bhurji" },
    },
    observation:
      "While generally popular, the Mix Veg component receives inconsistent feedback.",
    recommendation: "Balance the preparation of both Sabji dishes.",
    priority: "MEDIUM",
    periodStart: "2026-11-28",
    periodEnd: "2026-12-04",
    dishSnapshot: "{}",
    ...overrides,
  };
}

/**
 * The heading of a card is the element that carries the identity of
 * the subject the recommendation belongs to.
 */
function headingTexts(markup: string): string[] {
  const matches = markup.match(
    /<h[234][^>]*>([\s\S]*?)<\/h[234]>/g
  );

  return (matches ?? []).map((match) =>
    match
      .replace(/<[^>]+>/g, "")
      .replace(/&/g, "&")
      .trim()
  );
}

describe("dish recommendation identity", () => {
  it("shows the dish name as the heading of the card", () => {
    const markup = renderToStaticMarkup(
      <DishAiInsightCard dish={buildDish({})} />
    );

    expect(headingTexts(markup)).toContain("Baingan Masala");
  });

  it("keeps the priority, the observation and the recommendation", () => {
    const markup = renderToStaticMarkup(
      <DishAiInsightCard dish={buildDish({})} />
    );

    expect(markup).toContain("HIGH Priority");
    expect(markup).toContain(
      "Feedback indicates the dish is not consistently enjoyable."
    );
    expect(markup).toContain(
      "Re-evaluate the spice blend and preparation method."
    );
  });

  it("marks the card as AI intelligence", () => {
    const markup = renderToStaticMarkup(
      <DishAiInsightCard dish={buildDish({})} />
    );

    expect(markup).toContain("AI Dish Intelligence");
  });

  it("marks an inactive dish", () => {
    const markup = renderToStaticMarkup(
      <DishAiInsightCard dish={buildDish({ active: false })} />
    );

    expect(markup).toContain("Inactive dish");
  });

  it("falls back to a clear label for a missing dish name", () => {
    const markup = renderToStaticMarkup(
      <DishAiInsightCard dish={buildDish({ dishName: "" })} />
    );

    expect(headingTexts(markup)).toContain("Unknown dish");
  });

  it("falls back to a clear label for a blank dish name", () => {
    const markup = renderToStaticMarkup(
      <DishAiInsightCard dish={buildDish({ dishName: "   " })} />
    );

    expect(headingTexts(markup)).toContain("Unknown dish");
  });

  it("shows the empty state without an AI suggestion", () => {
    const markup = renderToStaticMarkup(
      <DishAiInsightCard
        dish={buildDish({ aiSuggestion: null })}
      />
    );

    expect(markup).toContain(
      "No AI recommendation is available for this dish yet."
    );
    expect(markup).not.toContain("Priority");
  });
});

describe("combination recommendation identity", () => {
  it("shows both dish names as the heading of the card", () => {
    const markup = renderToStaticMarkup(
      <CombinationSuggestionsList
        suggestions={[buildSuggestion({})]}
        loading={false}
        selectedSignature={null}
      />
    );

    expect(headingTexts(markup)).toContain(
      "Mix Veg + Paneer Bhurji"
    );
  });

  it("keeps the meal session and the analysis period", () => {
    const markup = renderToStaticMarkup(
      <CombinationSuggestionsList
        suggestions={[buildSuggestion({})]}
        loading={false}
        selectedSignature={null}
      />
    );

    expect(markup).toContain("Lunch session");
    expect(markup).toContain("2026-11-28");
    expect(markup).toContain("2026-12-04");
  });

  it("keeps the priority, the observation and the recommendation", () => {
    const markup = renderToStaticMarkup(
      <CombinationSuggestionsList
        suggestions={[buildSuggestion({})]}
        loading={false}
        selectedSignature={null}
      />
    );

    expect(markup).toContain("MEDIUM Priority");
    expect(markup).toContain(
      "While generally popular, the Mix Veg component receives inconsistent feedback."
    );
    expect(markup).toContain(
      "Balance the preparation of both Sabji dishes."
    );
  });

  it("shows the dinner session of a combination", () => {
    const markup = renderToStaticMarkup(
      <CombinationSuggestionsList
        suggestions={[
          buildSuggestion({
            combinationSignature: "DINNER|3|4",
            mealSession: "DINNER",
          }),
        ]}
        loading={false}
        selectedSignature={null}
      />
    );

    expect(markup).toContain("Dinner session");
  });

  it("shows the original slot roles when they are known", () => {
    const markup = renderToStaticMarkup(
      <CombinationSuggestionsList
        suggestions={[buildSuggestion({})]}
        loading={false}
        selectedSignature={null}
      />
    );

    expect(markup).toContain(
      "Originally served as Mix Veg + Paneer Bhurji"
    );
  });

  it("names the single known dish when one name is missing", () => {
    const markup = renderToStaticMarkup(
      <CombinationSuggestionsList
        suggestions={[
          buildSuggestion({
            sabjiTwoDishName: null,
            originalSlots: null,
          }),
        ]}
        loading={false}
        selectedSignature={null}
      />
    );

    expect(headingTexts(markup)).toContain("Mix Veg");
    expect(markup).not.toContain("Unknown combination");
  });

  it("falls back to a clear label when no name is known", () => {
    const markup = renderToStaticMarkup(
      <CombinationSuggestionsList
        suggestions={[
          buildSuggestion({
            sabjiOneDishName: null,
            sabjiTwoDishName: null,
            originalSlots: null,
          }),
        ]}
        loading={false}
        selectedSignature={null}
      />
    );

    expect(headingTexts(markup)).toContain("Unknown combination");
  });

  it("does not rely on the observation to carry the identity", () => {
    const markup = renderToStaticMarkup(
      <CombinationSuggestionsList
        suggestions={[
          buildSuggestion({
            observation:
              "The feedback of this pairing is mixed.",
          }),
        ]}
        loading={false}
        selectedSignature={null}
      />
    );

    /*
     * The heading carries the identity on its own, so the
     * observation text is not needed to identify the combination.
     */
    expect(headingTexts(markup)).toContain(
      "Mix Veg + Paneer Bhurji"
    );
  });
});
