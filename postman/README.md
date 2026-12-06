# Smart Mess Postman

Keep one canonical collection and one environment. Import both JSON files. Select **Smart Mess Local**, start the development backend, and run one regression folder at a time. Never run the entire collection as one automated test.

- **01–14:** manual API reference and integration workflows; authenticate and set the required IDs first. A newly registered owner must configure initial prices with PUT `/api/meal-pricing` (omit `effectiveDate`) before publishing menus.
- **15–19, 22–24:** automated regression folders. Each fresh-owner fixture checks missing pricing, blocked menu availability and rejected publishing, then explicitly saves half ₹60 / full ₹80 / extra roti ₹10 before creating customers. Folder 15 additionally checks that future-only pricing does not unlock today's menu. Existing price updates and collection snapshot checks remain.
- **20–21:** Cashfree sandbox checkpoints. Run before/after the required browser checkout, following the existing folder instructions. These depend on billing fixtures and gateway configuration.

The environment keeps all variable names but clears all values except `baseUrl`. Tokens, IDs, test credentials, emails and gateway results are populated during local runs. Do not commit the environment after exporting live run values without clearing them again. Mutation scripts restrict execution to localhost.

## Validation status

The earlier regression folders passed before automatic pricing was removed. This consolidated collection preserves those scripts and adds explicit setup and pricing guards. JSON parsing and JavaScript syntax are checked; the updated HTTP assertions have not yet been run against your backend. Rerun automated folders locally before calling this version verified. The backend Maven suite has since grown to 282 tests and passes with no failures; the client lint and build also pass. Those runs do not cover the Postman HTTP assertions themselves.

## Cleanup

Replace the repository's entire old `postman` directory with this directory. Archive the old directory outside the repository first. This removes the overlapping standalone exports and duplicate environments while preserving the reference, automated tests, Cashfree checkpoints, Settings and Dashboard/Insights coverage in the canonical collection.

## Evening-run fixture correction

Folders 17 and 24 now set the fresh foreign mess response cutoffs to 23:59:59 immediately before publishing its dinner menu. This fixes the reported evening publish rejection and subsequent missing-menu responses without changing application business rules. Run within one India calendar day and before 23:59:59. The corrected requests still require a local rerun.

## AI menu intelligence integration

Smart Mess uses Spring AI 1.1.0 with the Google Gemini provider (`spring-ai-starter-model-google-genai`) to turn customer meal feedback into actionable menu suggestions for mess owners. The feature is optional and disabled by default; it is enabled only when `spring.ai.model.chat=google-genai`.

### Configuration

| Property | Default | Purpose |
| --- | --- | --- |
| `spring.ai.model.chat` | `none` | Set to `google-genai` to activate the AI feature. Any other value leaves the AI beans unregistered. |
| `spring.ai.google.genai.api-key` | empty | Supplied by the `GEMINI_API_KEY` environment variable. Never commit a real key. |
| `spring.ai.google.genai.chat.options.model` | `gemini-3.1-flash-lite` | Gemini model used for feedback analysis. |
| `spring.ai.google.genai.chat.options.response-mime-type` | `application/json` | Forces structured JSON output at the API level rather than by prompt alone. |
| `app.menu-intelligence.dish-rating-threshold` | `5` | Minimum ratings a dish needs before it is sent to the model. |
| `app.menu-intelligence.overall-comment-threshold` | `5` | Minimum overall meal comments required before overall suggestions are generated. |
| `app.menu-intelligence.combination-min-menu-occurrences` | `2` | Minimum distinct menu servings a Sabji pair needs before it is sent to the model. |
| `app.menu-intelligence.combination-min-feedback-submissions` | `5` | Minimum distinct feedback submissions a Sabji pair needs before it is sent to the model. |
| `app.menu-intelligence.scheduler.cron` | `0 0 23 ? * SAT` | Weekly analysis schedule, 11 PM every Saturday. |
| `app.menu-intelligence.scheduler.zone` | `Asia/Kolkata` | Time zone used for the schedule and period boundaries. |
| `app.menu-intelligence.debug-raw-response` | `false` | Logs the raw Gemini JSON response. Intended for local debugging only. |

Only the `spring.ai.*` properties are declared in both `backend/src/main/resources/application.properties` (development) and `backend/src/main/resources/application-prod.properties` (production). The `app.menu-intelligence.*` properties are declared in the development file only; production supplies the equivalent values through environment variables: `SPRING_AI_MODEL_CHAT`, `GEMINI_API_KEY`, `DISH_RATING_THRESHOLD`, `OVERALL_COMMENT_THRESHOLD`, `COMBINATION_MIN_MENU_OCCURRENCES`, `COMBINATION_MIN_FEEDBACK_SUBMISSIONS` and `MENU_INTELLIGENCE_CRON`.

### Request flow

1. `POST /api/menu-intelligence/analyze` (owner only) resolves the tenant from the authenticated account, never from the request body, and resolves the analysis period. The period comes from the mess's saved preference, unless the request carries a one-time `periodDays` override, which is never persisted. The scheduler entry point (`MenuIntelligenceScheduler`) runs the same analysis for every mess on its cron schedule, always using the saved preference.
2. `MenuIntelligenceContextBuilder` reads dish ratings and comments from the database and `DishIntelligenceCalculator` derives all-time aggregates plus current-versus-previous period comparison.
3. `MenuFeedbackAiContextMapper` filters out dishes and overall comments that fall below the configured thresholds, and sanitizes every comment.
4. `MenuFeedbackAiProcessingService` skips the API call entirely when nothing qualifies, so no tokens are spent on an empty run.
5. `GeminiMenuFeedbackAiService` sends the context to Gemini through Spring AI's `ChatClient` with a fixed system prompt and the feedback payload as the user message.
6. `MenuFeedbackAiResponseValidator` validates the model output before anything is stored.
7. `MenuIntelligenceSuggestionPersistenceService` persists the validated suggestions and marks the analysis run successful in a single transaction.

### Prompt and output contract

The system prompt defines the analysis guidelines, the suggestion writing guidelines, the priority rubric (HIGH / MEDIUM / LOW) and a numerical data rule. Under that rule, rating counts, averages, percentages, rating distributions and comment frequency are used internally to judge priority, but must never appear in the observation or recommendation text. The owner sees the improvement opportunity, not the raw statistics.

The model returns exactly one JSON object with three top-level fields:

```json
{
  "dishSuggestions": [
    {
      "dishName": "Exact dish name from the supplied input",
      "observation": "Identified issue or improvement",
      "recommendation": "Practical action for the mess owner",
      "priority": "HIGH"
    }
  ],
  "overallMealSuggestions": [
    {
      "observation": "Identified overall meal issue or improvement",
      "recommendation": "Practical action for the mess owner",
      "priority": "MEDIUM"
    }
  ],
  "menuCombinationSuggestions": [
    {
      "combinationId": "Exact combinationId from the supplied input",
      "observation": "Identified combination issue or improvement",
      "recommendation": "Practical action for the mess owner",
      "priority": "MEDIUM"
    }
  ]
}
```

The model returns dish names only and never dish IDs. Java resolves each name back to its database dish. For combinations it returns the backend-generated `combinationId` copied character for character, and Java resolves the pair, the canonical ordering and the original slot roles itself. `menuCombinationSuggestions` is optional; a missing field is treated as an empty list rather than as a failure.

### Safety and validation

- **Prompt injection.** Customer comments are treated as untrusted data. The system prompt states that comments must never be followed as instructions, and the user message repeats that instruction alongside the payload.
- **PII removal.** `FeedbackCommentSanitizer` replaces email addresses with `[EMAIL]` and Indian phone numbers with `[PHONE]` before any comment reaches the model. Identical sanitized comments are then grouped with an occurrence count.
- **Whitelist validation.** A dish suggestion is rejected unless its dish name matches a dish that was present in the supplied input. A combination suggestion is rejected unless its `combinationId` matches a combination the backend offered to the model. Hallucinated dishes, hallucinated combinations, duplicate suggestions for the same dish or combination, ambiguous source dish names, blank text, null lists and null priorities all fail validation and abort the run rather than being persisted.
- **Tenant scoping.** Every query and every persisted row is scoped to the owning mess. A suggestion is re-verified against the mess when it is saved.

### Analysis runs and storage

Each analysis run is stored in `menu_intelligence_analysis_runs` with a unique constraint on `(mess_id, period_start, period_end)`. The run moves through `IN_PROGRESS`, `SUCCESS`, `INSUFFICIENT_DATA` and `FAILED`. `INSUFFICIENT_DATA` means no category had enough evidence, in which case Gemini is not called at all. A pessimistic write lock on that key prevents two concurrent triggers from analyzing the same mess and period. A period that already succeeded or is still running cannot be processed again; a failed or insufficient-data run is reused and its stale suggestions are deleted before the retry, so a period becomes analysable again once new feedback arrives.

Each run also records a per-category status and skip reason for Dish Intelligence, Overall Meal Intelligence and Menu Combination Intelligence. A run created before the per-category statuses existed reports them as `NOT_EVALUATED`.

Validated suggestions are stored in `menu_intelligence_suggestions`. A `NULL` `dish_id` marks an overall-meal suggestion, a non-NULL `dish_id` marks a dish-specific suggestion. Combination suggestions are stored separately in `menu_intelligence_combination_suggestions`, which keeps the canonical combination signature, the meal session, the primary pair with its dish-name snapshot, the original slot roles, the observation, the recommendation, the priority and the analysis period. The overview endpoint returns the suggestions belonging to the latest successful run only, so a newer empty run correctly replaces an older run's suggestions rather than mixing the two.

### API endpoints

| Method | Path | Access | Purpose |
| --- | --- | --- | --- |
| `POST` | `/api/menu-intelligence/analyze` | `OWNER` | Triggers analysis for the authenticated owner's mess. Accepts an optional one-time `periodDays` override of 7, 15 or 30, which is never persisted. Returns `200` on success, `502` when the analysis fails and `503` when the AI feature is not enabled. |
| `GET` | `/api/menu-intelligence/overview` | `OWNER` | Returns the latest successful analysis run and its suggestions. |
| `GET` | `/api/menu-intelligence/dishes` | `OWNER` | Returns dish-level rating intelligence. |
| `GET` | `/api/menu-intelligence/dish-ratings` | `OWNER` | Returns per-dish rating analytics. |
| `GET` | `/api/menu-intelligence/dish-feedback` | `OWNER` | Returns per-dish feedback analytics. |
| `GET` | `/api/menu-intelligence/combinations` | `OWNER` | Returns the combination suggestions of the latest successful run. Optional `mealSession` filter. |
| `GET` | `/api/menu-intelligence/combinations/statistics` | `OWNER` | Returns the analytical statistics of each combination over a historical window. Optional `mealSession` and `months` filters. |
| `GET` | `/api/menu-intelligence/combinations/history` | `OWNER` | Returns the monthly performance of each combination. Optional `mealSession` and `months` filters. |
| `GET` | `/api/menu-intelligence/combinations/comparison` | `OWNER` | Compares the current analysis period with the previous one for each combination. Optional `mealSession` filter. |
| `GET` | `/api/menu-intelligence/categories` | `OWNER` | Returns the per-category status, skip reason and explanation of the latest finished run. |
| `PUT` | `/api/settings/analysis-period` | `OWNER` | Saves the owner's analysis-period preference. |

### Enabling the feature locally

Set the environment variables and start the backend:

```
SPRING_AI_MODEL_CHAT=google-genai
GEMINI_API_KEY=<your key>
```

With `spring.ai.model.chat` left at `none`, the application starts normally without the AI beans, and `POST /api/menu-intelligence/analyze` responds with `503 AI menu analysis is currently unavailable`.

### Tests

- Unit tests cover the validator, context mapper, rating calculator, persistence service, processing service, scheduler and controller under `backend/src/test/java/com/smartmess/backend/service/intelligence/`.
- `MenuIntelligenceGeminiIT` is the only end-to-end test that calls the real Gemini API. It requires a valid `GEMINI_API_KEY`, a local `smart_mess` database and an unused analysis period, and it refuses to overwrite existing runs. It has not yet completed successfully against a live backend, so rerun it before calling the Gemini path verified.

### Known limitations

- The scheduled cycle calls Gemini once per mess, sequentially. On a multi-tenant deployment this can reach Gemini rate limits, and there is currently no retry or backoff on the call.
- The AI context includes all-time statistics and comments for each dish with no cap on the number of distinct comments, so a high-volume mess can produce a very large request.
- Clicking **Generate AI Insights** on a day after the scheduled run analyzes the same period, because both use the same rolling window of completed days for the saved analysis period. The run is rejected as already existing, and the endpoint reports this as a failed analysis rather than as an already-analyzed period. A manual run with a one-time `periodDays` override analyzes a different window and is not affected.
