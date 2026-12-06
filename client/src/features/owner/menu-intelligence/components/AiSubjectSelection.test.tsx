import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";

import AiSubjectSelector from "./AiSubjectSelector";
import CombinationSuggestionsList from "./CombinationSuggestionsList";
import OverallMenuSuggestions from "./OverallMenuSuggestions";

import { buildCombinationSelectorOptions } from "../utils";

import type {
  MenuCombinationSuggestion,
  MenuIntelligenceOverview,
} from "../types";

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

const twoCombinations: MenuCombinationSuggestion[] = [
  buildSuggestion({}),
  buildSuggestion({
    combinationSignature: "DINNER|3|4",
    mealSession: "DINNER",
    sabjiOneDishId: 3,
    sabjiOneDishName: "Aloo Gobi",
    sabjiTwoDishId: 4,
    sabjiTwoDishName: "Cabbage Peas",
    observation: "The dinner pairing is served often.",
    recommendation: "Keep the preparation of both dishes steady.",
    priority: "HIGH",
  }),
];

function buildOverview(
  suggestions: MenuIntelligenceOverview["suggestions"]
): MenuIntelligenceOverview {
  return {
    analysis: {
      periodStart: "2026-11-28",
      periodEnd: "2026-12-04",
      completedAt: "2026-12-05T00:00:00",
      suggestionCount: suggestions.length,
    },
    suggestions,
  };
}

describe("AiSubjectSelector", () => {
  it("renders an option for every subject", () => {
    const markup = renderToStaticMarkup(
      <AiSubjectSelector
        id="subject"
        label="Select Dish"
        value="a"
        options={[
          { value: "a", label: "Mix Veg" },
          { value: "b", label: "Paneer Bhurji" },
        ]}
        onChange={() => undefined}
      />
    );

    expect(markup).toContain("Select Dish");
    expect(markup).toContain("Mix Veg");
    expect(markup).toContain("Paneer Bhurji");
    expect(markup).toContain('id="subject"');
  });

  it("stays visible when only one subject exists", () => {
    const markup = renderToStaticMarkup(
      <AiSubjectSelector
        id="subject"
        label="Select Dish"
        value="a"
        options={[{ value: "a", label: "Mix Veg" }]}
        onChange={() => undefined}
      />
    );

    expect(markup).toContain("Select Dish");
    expect(markup).toContain("Mix Veg");
    expect(markup).toContain('id="subject"');
  });

  it("renders nothing when no subject exists", () => {
    const markup = renderToStaticMarkup(
      <AiSubjectSelector
        id="subject"
        label="Select Dish"
        value="a"
        options={[]}
        onChange={() => undefined}
      />
    );

    expect(markup).toBe("");
  });
});

describe("combination suggestion selection", () => {
  it("offers every combination when more than one exists", () => {
    const options = buildCombinationSelectorOptions(
      twoCombinations
    );

    expect(options).toHaveLength(2);
    expect(options[0].label).toBe(
      "Mix Veg + Paneer Bhurji · Lunch"
    );
    expect(options[1].label).toBe(
      "Aloo Gobi + Cabbage Peas · Dinner"
    );

    const markup = renderToStaticMarkup(
      <AiSubjectSelector
        id="ai-combination-selector"
        label="Select Combination"
        value={options[0].value}
        options={options}
        onChange={() => undefined}
        hint="2 combinations with an AI recommendation"
      />
    );

    expect(markup).toContain("Select Combination");
    expect(markup).toContain("Mix Veg + Paneer Bhurji · Lunch");
    expect(markup).toContain("Aloo Gobi + Cabbage Peas · Dinner");
    expect(markup).toContain(
      "2 combinations with an AI recommendation"
    );
  });

  it("shows the selected combination", () => {
    const markup = renderToStaticMarkup(
      <CombinationSuggestionsList
        suggestions={twoCombinations}
        loading={false}
        selectedSignature="DINNER|3|4|DINNER"
      />
    );

    expect(markup).toContain("Aloo Gobi + Cabbage Peas");
    expect(markup).toContain("Dinner session");
    expect(markup).toContain("HIGH Priority");
    expect(markup).toContain(
      "The dinner pairing is served often."
    );
  });

  it("falls back to the first combination for an unknown choice", () => {
    const markup = renderToStaticMarkup(
      <CombinationSuggestionsList
        suggestions={twoCombinations}
        loading={false}
        selectedSignature="REMOVED|9|9|DINNER"
      />
    );

    expect(markup).toContain("Mix Veg + Paneer Bhurji");
    expect(markup).toContain("Lunch session");
  });

  it("keeps the selector visible when only one combination exists", () => {
    const options = buildCombinationSelectorOptions([
      buildSuggestion({}),
    ]);

    const selectorMarkup = renderToStaticMarkup(
      <AiSubjectSelector
        id="ai-combination-selector"
        label="Select Combination"
        value={options[0].value}
        options={options}
        onChange={() => undefined}
        hint="1 combination with an AI recommendation"
      />
    );

    expect(selectorMarkup).toContain("Select Combination");
    expect(selectorMarkup).toContain(
      "Mix Veg + Paneer Bhurji · Lunch"
    );
    expect(selectorMarkup).toContain(
      "1 combination with an AI recommendation"
    );

    const markup = renderToStaticMarkup(
      <CombinationSuggestionsList
        suggestions={[buildSuggestion({})]}
        loading={false}
        selectedSignature={null}
      />
    );

    expect(markup).toContain("Mix Veg + Paneer Bhurji");
  });

  it("shows the empty state without any combination", () => {
    const markup = renderToStaticMarkup(
      <CombinationSuggestionsList
        suggestions={[]}
        loading={false}
        selectedSignature={null}
      />
    );

    expect(markup).toContain("No combination suggestions");
    expect(markup).not.toContain("Select Combination");
  });
});

describe("overall meal recommendation selection", () => {
  const twoOverall = buildOverview([
    {
      dishName: null,
      observation: "The overall meal is well received.",
      recommendation: "Maintain the current menu balance.",
      priority: "LOW",
    },
    {
      dishName: null,
      observation: "The portion sizes vary between the sessions.",
      recommendation: "Keep the portion sizes consistent.",
      priority: "HIGH",
    },
  ]);

  it("offers every overall meal recommendation", () => {
    const markup = renderToStaticMarkup(
      <OverallMenuSuggestions
        overview={twoOverall}
        selectedIndex={null}
        onSelectedIndexChange={() => undefined}
      />
    );

    expect(markup).toContain("Select Recommendation");
    expect(markup).toContain("Recommendation 1 · LOW priority");
    expect(markup).toContain("Recommendation 2 · HIGH priority");
    expect(markup).toContain(
      "2 overall meal recommendations"
    );
  });

  it("shows the selected overall meal recommendation", () => {
    const markup = renderToStaticMarkup(
      <OverallMenuSuggestions
        overview={twoOverall}
        selectedIndex={1}
        onSelectedIndexChange={() => undefined}
      />
    );

    expect(markup).toContain("HIGH Priority");
    expect(markup).toContain(
      "The portion sizes vary between the sessions."
    );
    expect(markup).toContain(
      "Keep the portion sizes consistent."
    );
  });

  it("falls back to the first recommendation for an unknown choice", () => {
    const markup = renderToStaticMarkup(
      <OverallMenuSuggestions
        overview={twoOverall}
        selectedIndex={9}
        onSelectedIndexChange={() => undefined}
      />
    );

    expect(markup).toContain("LOW Priority");
    expect(markup).toContain(
      "The overall meal is well received."
    );
  });

  it("keeps the selector visible when only one recommendation exists", () => {
    const markup = renderToStaticMarkup(
      <OverallMenuSuggestions
        overview={buildOverview([
          {
            dishName: null,
            observation: "The overall meal is well received.",
            recommendation: "Maintain the current menu balance.",
            priority: "LOW",
          },
        ])}
        selectedIndex={null}
        onSelectedIndexChange={() => undefined}
      />
    );

    expect(markup).toContain("Select Recommendation");
    expect(markup).toContain("Recommendation 1 · LOW priority");
    expect(markup).toContain("1 overall meal recommendation");
    expect(markup).toContain(
      "The overall meal is well received."
    );
  });

  it("shows the empty state without any overall meal recommendation", () => {
    const markup = renderToStaticMarkup(
      <OverallMenuSuggestions
        overview={buildOverview([])}
        selectedIndex={null}
        onSelectedIndexChange={() => undefined}
      />
    );

    expect(markup).toContain("No overall meal suggestions");
    expect(markup).not.toContain("Select Recommendation");
  });

  it("does not treat a dish suggestion as an overall meal one", () => {
    const markup = renderToStaticMarkup(
      <OverallMenuSuggestions
        overview={buildOverview([
          {
            dishName: "Baingan Masala",
            observation: "The dish is too oily.",
            recommendation: "Reduce the oil.",
            priority: "HIGH",
          },
        ])}
        selectedIndex={null}
        onSelectedIndexChange={() => undefined}
      />
    );

    expect(markup).toContain("No overall meal suggestions");
    expect(markup).not.toContain("The dish is too oily.");
  });
});
