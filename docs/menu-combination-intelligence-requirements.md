# Smart Mess — Menu Combination Intelligence
## Development Requirements & Phase-by-Phase Implementation Plan

**Version:** 1.3  
**Status:** Phases 0–7 completed. Merged to `main` via pull request #76 (`8742f1f`) and deployed to production on 2026-12-06. Live Gemini production execution remains unverified because production does not yet hold sufficient real feedback evidence.  
**Project:** Smart Mess – Smart Meal Planning & Mess Operations Platform

---

# 1. Feature Vision

Introduce **Menu Combination Intelligence** into the existing Smart Mess intelligence system.

The feature should help mess owners understand how combinations of dishes perform together, identify successful and unsuccessful combinations, and make better decisions about future menus.

The system should identify:

- Which Sabji combinations consistently perform well.
- Which combinations consistently perform poorly.
- Which combinations have mixed or inconsistent performance.
- Whether supporting dishes such as Dal, Rice and Sweet influence combination performance.
- Which combinations should be repeated, reconsidered or monitored further.

The objective is to improve menu decisions using actual customer feedback rather than guesses.

**Important:** This is an extension of the existing Menu Intelligence system, not a separate AI product or independent analysis engine.

# 2. Existing Intelligence Architecture

The existing application already has three relevant intelligence capabilities:

1. **Dish Intelligence** — individual dish performance.
2. **Overall Meal Intelligence** — feedback about the complete meal.
3. **Menu Combination Intelligence** — the new feature.

All three must appear together in one unified Menu Intelligence dashboard while retaining independent analysis, eligibility and status handling.

Existing backend architecture must be extended rather than replaced.

Relevant existing components include:

- MenuIntelligenceAnalysisService
- MenuIntelligenceContextBuilder
- MenuFeedbackAiContextMapper
- MenuFeedbackAiProcessingService
- GeminiMenuFeedbackAiService
- MenuFeedbackAiResponseValidator
- MenuIntelligenceSuggestionPersistenceService
- Existing analysis scheduler and manual trigger
- Existing frontend Menu Intelligence hooks and components

The existing one-request-per-mess analysis architecture should remain.

# 3. Combination Definition and Analysis Priorities

## 3.1 Primary combination

The primary combination consists of:

- Sabji 1
- Sabji 2

Both dishes must be available.

A combination requires at least two available Sabji dishes.

If either Sabji slot is empty, do not analyse a combination for that menu.

Do not create a separate single-Sabji combination analysis.

## 3.2 Combination identity

Combination identity must be based on existing dish IDs.

Pair order must not matter.

For example:

- Aloo + Paneer
- Paneer + Aloo

Both represent the same primary combination.

Use canonical ordering of the two dish IDs for identity.

Preserve the original Sabji 1 and Sabji 2 slot information separately as display and contextual metadata.

Do not use fuzzy matching or automatically merge different dish records.

Dish names are display information, while dish IDs are the technical identity.

Persist dish-name snapshots with combination suggestions so future dish renames cannot rewrite previously generated suggestion descriptions.

## 3.3 Supporting menu fields

Other menu fields include:

- Dal
- Rice
- Sweet

These are secondary dimensions.

The analysis priority must be:

1. Analyse the primary Sabji pair.
2. Investigate supporting dish variations when sufficient evidence exists.
3. Identify meaningful patterns involving supporting dishes without treating them as equally important to the primary Sabji pair.

Example:

Aloo + Paneer served with Dal Fry and Rice remains the same primary combination as Aloo + Paneer served with Dal Tadka and Rice.

Supporting variations may be analysed separately when enough evidence exists.

Do not introduce arbitrary fixed percentage weights.

## 3.4 Lunch and Dinner separation

Lunch and Dinner must be analysed independently.

The same Sabji pair served at Lunch and Dinner represents separate analytical contexts.

Do not combine their performance into one result.

# 4. Analysis Period — Owner Controlled

The analysis period must be configurable by the mess owner.

## 4.1 Available options

Provide three supported options:

- 7 days
- 15 days
- 30 days

Default value for existing and newly created owners: **7 days**.

## 4.2 Preference storage

Save the selected analysis period at mess/owner settings level using the existing MessSettings architecture.

The saved preference must survive application restarts.

Follow the existing settings update patterns.

## 4.3 Date calculation

Do not force Saturday as the analysis-period anchor.

Use dynamically calculated completed-day windows.

For a selected period of N days:

- Current period end = yesterday.
- Current period start = yesterday minus (N - 1) days.
- Previous period end = the day before the current period start.
- Previous period start = previous period end minus (N - 1) days.

Example for a 15-day selection:

- Current period: latest 15 completed days.
- Previous period: immediately preceding 15 completed days.

Use the mess's configured timezone, currently Asia/Kolkata.

The current and previous windows must be equal in length and non-overlapping.

Do not include partial current-day feedback in the analysis window.

## 4.4 Scheduled and manual analysis

Scheduled analysis must use the saved owner preference.

Manual analysis must also use the saved preference by default.

An optional one-time manual override may be provided using the supported values 7, 15 and 30.

A manual override must never silently update the saved preference.

All three intelligence categories must use the same selected period within one analysis run.

## 4.5 Historical graphs

Historical graphs must use the available historical feedback independently of the selected AI analysis period.

For example, selecting 7 days must not restrict historical graphs to only seven days.

Use actual stored historical data.

Never fabricate historical trends or missing values.

# 5. Feedback and Evidence Rules

## 5.1 Existing feedback system

Reuse the existing customer feedback form and stored records.

Do not create another feedback form, duplicate feedback records or introduce a new overall meal rating.

Existing feedback structure:

- MealFeedback
- DishFeedbackRating
- MealRecord
- Menu
- Dish

The audit confirmed that one MealFeedback can produce multiple DishFeedbackRating observations.

Therefore, combination calculations must count distinct feedback submissions, not observation rows.

Required counting:

- Menu occurrences: COUNT(DISTINCT menuId).
- Feedback submissions: COUNT(DISTINCT mealFeedbackId).
- Customers: COUNT(DISTINCT customerId).

Never sum observation rows across multiple dishes to calculate combination feedback counts.

## 5.2 Ratings

Ratings are the primary performance evidence.

Use the ratings of the two primary Sabji dishes to calculate combination performance.

For each feedback submission, calculate a derived combination rating using the two Sabji ratings.

Aggregate these derived values to calculate:

- Average combination rating.
- Rating distribution.
- Performance consistency.
- Variation across repeated menu occurrences.

The derived combination rating must never be labelled as a customer-submitted overall meal rating.

The application does not currently collect an overall meal rating.

## 5.3 Serving occurrences

One distinct Menu record in which a combination was served represents one serving occurrence.

Count occurrences independently for Lunch and Dinner.

Multiple customers rating the same menu do not increase the number of serving occurrences.

## 5.4 Comments — two distinct types

Reuse the existing comment functionality.

The existing feedback form already allows customers to select a specific dish when submitting a comment.

Do not change or duplicate that functionality.

**A. Overall meal comments**

These are comments where `commentedDish == null`.

Use them as context about the complete meal or combination only when the feedback-to-menu attribution is reliable.

**B. Dish-specific comments**

These are comments where `commentedDish` identifies a selected dish.

Use them as context for that particular dish within the combination, only when the selected dish belongs to the relevant combination and the menu attribution is reliable.

Example:

If a customer comments that Paneer was oily, this does not automatically mean the complete Aloo + Paneer combination performed poorly.

Gemini must receive these comment types separately and understand their attribution.

Comments are supporting evidence. Ratings remain primary.

Comments are not mandatory for eligibility.

A single feedback submission must not be counted multiple times simply because it has multiple analytical observations.

Existing Dish Intelligence processing must remain unchanged.

## 5.5 MealOption context

The existing MealRecord contains MealOption (HALF/FULL).

Include this information in the combination analytical context as a supporting dimension.

Do not automatically split every primary combination into independent HALF and FULL combinations.

Where sufficient evidence exists, the system may identify differences in performance between meal options.

MealOption must not become a separate mandatory eligibility requirement.

# 6. Eligibility and Minimum Evidence

A combination must have enough actual evidence before Gemini is asked to interpret it.

Initial configurable defaults:

| Requirement | Minimum |
|---|---:|
| Distinct menu occurrences | 2 |
| Distinct feedback submissions | 5 |

Both conditions must be satisfied.

These thresholds must be configurable through existing application properties.

Distinct customer count should also be calculated and displayed as a confidence indicator, but no separate minimum customer threshold is required initially.

## 6.1 Aggregation

Aggregate feedback across repeated servings within the selected analysis period.

Do not require every individual serving to independently meet the feedback threshold.

## 6.2 Insufficient evidence

If a combination does not meet the thresholds:

- Do not ask Gemini to guess.
- Do not generate a recommendation.
- Record why evidence is insufficient.
- Display the missing evidence where appropriate.
- Reconsider the combination automatically in future analysis runs.

Do not analyse hypothetical or never-served combinations.

## 6.3 Performance classification

Use average performance and consistency together.

The system should distinguish:

- Consistently popular.
- Generally popular but inconsistent.
- Consistently poor.
- Mixed or inconclusive.

Avoid basing recommendations on a single unusually high or low rating.

The actual classification logic and thresholds must be deterministic and testable.

# 7. Performance Metrics and Recommendations

For every eligible combination, calculate and retain:

- Primary dish pair.
- Lunch/Dinner context.
- Distinct serving occurrences.
- Distinct feedback submissions.
- Distinct customers.
- Derived average combination rating.
- Rating distribution.
- Performance consistency.
- Current-period performance.
- Previous-period performance.
- Recent performance trend.
- Supporting dish variations where evidence permits.
- Relevant overall and dish-specific comments.
- HALF/FULL meal-option context where useful.

## 7.1 Recommendation categories

The system should provide meaningful recommendations such as:

- Repeat this combination.
- Keep this combination in rotation.
- Reconsider this combination.
- Review the supporting dish variation.
- Continue monitoring because performance is inconsistent.

Each recommendation must include:

1. Performance classification.
2. Supporting evidence.
3. Explanation of the observed pattern.
4. Actionable recommendation.
5. Priority.
6. Relevant comments where available.

Only show meaningful actionable suggestions in the primary recommendation area.

Other eligible combinations must remain accessible through their statistics and performance views.

Distinguish clearly between:

- Insufficient data.
- Eligible analysis with no actionable recommendations.
- Eligible analysis with recommendations.

# 8. Three Independent Intelligence Categories

The unified dashboard must contain:

1. Dish Intelligence.
2. Overall Meal Intelligence.
3. Menu Combination Intelligence.

Each category must maintain its own:

- Eligibility.
- Analysis status.
- Skip reason.
- Suggestions.
- Relevant evidence.

One category being ineligible must not prevent the other categories from being analysed.

## 8.1 Run-level status

Introduce an `INSUFFICIENT_DATA` analysis run status.

Required behaviour:

- If all three categories are ineligible, mark the run `INSUFFICIENT_DATA` and do not call Gemini.
- If at least one category is eligible and processing succeeds, mark the run `SUCCESS`.
- If a technical failure prevents successful processing, mark the run `FAILED`.

Persist category-level outcomes separately.

A successful category with no actionable suggestions must remain distinguishable from an ineligible category.

## 8.2 Reanalysis

An `INSUFFICIENT_DATA` period must be eligible for reanalysis when new feedback becomes available.

Reuse the existing run lifecycle safely, following the existing FAILED-run recovery pattern.

Successful periods must retain the existing protection against accidental duplicate analysis.

The existing unique run identity is `(mess_id, period_start, period_end)`.

Do not create separate analysis runs for each intelligence category.

# 9. Gemini Responsibilities

Preserve the existing Java + Spring AI + Gemini architecture.

## Java responsibilities

Java must own:

- Data retrieval.
- Tenant isolation.
- Grouping and combination identity.
- Pair-order normalization.
- Rating calculations.
- Serving occurrence calculations.
- Distinct feedback and customer counts.
- Eligibility checks.
- Comment attribution.
- Comment sanitization.
- Historical comparisons.
- Context preparation.
- Response validation.
- Persistence.
- Run lifecycle and category statuses.

## Gemini responsibilities

Gemini should only interpret the structured evidence prepared by Java and produce explanations and actionable recommendations.

It must not:

- Invent combinations.
- Invent statistics.
- Calculate eligibility from raw database records.
- Guess missing evidence.
- Change dish identities.
- Create recommendations for combinations not included in the eligible evidence.

## 9.1 One request per mess per run

Maintain one Gemini request per mess per analysis run.

The request must contain the eligible evidence for all three intelligence categories.

Extend the existing `MenuFeedbackAiContext` and response structure.

Do not introduce separate Gemini calls or a separate AI service for combinations.

## 9.2 Response contract

Add a `menuCombinationSuggestions` response field.

Each suggestion must reference a backend-generated combination ID.

The backend must supply the eligible combination IDs and corresponding evidence.

Gemini must not invent combination IDs or descriptions.

The validator must check:

- Combination ID exists in the eligible whitelist.
- No duplicate combination suggestion exists.
- Required response fields are present.
- Priority is valid.
- Recommendation references the supplied evidence.

A missing optional `menuCombinationSuggestions` field must be treated as an empty list, not as a reason to fail the entire analysis run.

Keep existing strict validation for current response fields.

## 9.3 Model verification

Before implementing the Gemini integration phase, verify that the configured model ID `gemini-3.1-flash-lite` is available and valid using the appropriate Google AI documentation or AI Studio.

This is a blocking verification before live integration testing.

Do not assume the existing configured model is valid merely because it appears in application properties.

# 10. Persistence and Database Design

Extend the existing analysis persistence architecture.

## 10.1 New combination suggestion table

Create a dedicated entity/table:

`MenuIntelligenceCombinationSuggestion`

Expected information:

- Suggestion ID.
- Mess ID.
- Analysis run ID.
- Canonical combination signature.
- Meal session.
- Original slot-role information.
- Dish-name snapshot.
- Description.
- Observation.
- Recommendation.
- Priority.
- Period start.
- Period end.
- Audit timestamps where appropriate.

A JSON dish snapshot is sufficient for the current read requirements, provided it contains the dish IDs, names and relevant slot information.

Do not introduce a join table without a concrete query requirement.

## 10.2 Existing run table

Extend `MenuIntelligenceAnalysisRun` with:

- `INSUFFICIENT_DATA` run status.
- Dish Intelligence status.
- Overall Meal Intelligence status.
- Menu Combination Intelligence status.
- Category-specific skip reasons.

Choose a maintainable representation consistent with the existing entity and API conventions.

### 10.2.1 Category status storage

The three category status fields use native MySQL ENUM mapping through `@Enumerated(EnumType.STRING)`, which is the convention used by every enum column in this schema. The permitted values are derived from the Java enum constants, so the `length` attribute is not the storage type for a mapped enum.

The category status columns are nullable, so they can be added to an existing table without a destructive constraint change. Analysis runs created before the per-category statuses existed keep a null value, which is read as `NOT_EVALUATED`.

Adding a new category status requires updating the Java enum and the database schema together. The schema update is applied when the application starts, so the column accepts the new value before it can be written. The category skip reasons are stored as `VARCHAR(64)`.

## 10.3 MessSettings

Add `analysisPeriodDays`, defaulting to 7.

Use the existing MessSettings service and controller patterns.

## 10.4 Existing data

Do not unnecessarily change:

- Menu.
- Dish.
- MealFeedback.
- DishFeedbackRating.
- MealRecord.

The audit verified that the existing relationships already provide the required feedback-to-menu-to-dish linkage.

The feature should primarily be a read-side analytical extension.

## 10.5 Schema safety

The current project does not use Flyway or Liquibase.

Both development and production configuration use `ddl-auto=update`. The README describes the production setting the same way.

The Menu Combination Intelligence schema changes were applied to the production database through Hibernate when pull request #76 was deployed on 2026-12-06, and the resulting schema was verified afterwards. The changes were additive and backward compatible, and the existing production analysis data was preserved.

Before adding schema changes:

- Inspect the current entity and database conventions.
- Identify the exact new columns and tables.
- Ensure changes are backward compatible.
- Verify schema creation against a local/test database.
- Do not make destructive schema changes.
- Do not alter production data manually.

Do not introduce a migration framework as unrelated scope unless a concrete safety requirement justifies it.

# 11. Backend Requirements

Extend the existing services and repositories.

Expected backend work includes:

- Combination observation retrieval or safe reuse of existing observations.
- Combination grouping and canonical identity.
- Distinct menu, feedback and customer counting.
- Derived combination rating calculation.
- Consistency and trend calculation.
- Supporting dish variation analysis.
- Overall and dish-specific comment attribution.
- MealOption context.
- Independent combination eligibility.
- Shared dynamic analysis-period resolution.
- Saved period preference.
- Optional manual period override.
- Per-category statuses.
- `INSUFFICIENT_DATA` run lifecycle.
- Combination suggestion persistence.
- Gemini response validation.
- API response support.

Reuse existing sanitization, tenant-isolation, transaction and persistence patterns.

Do not duplicate existing Dish Intelligence calculations unnecessarily.

# 12. Frontend Requirements

## 12.1 Unified dashboard

Display all three intelligence categories together.

The new Menu Combination Intelligence section must fit the existing dashboard structure.

Do not redesign unrelated parts of the application.

Mount the existing `OverallMenuSuggestions.tsx` component where appropriate, because the audit confirmed it currently exists but is not imported or displayed.

## 12.2 Analysis period settings

Provide the owner with a simple setting:

- 7 days.
- 15 days.
- 30 days.

Show the currently saved selection.

Changes must be persisted through the existing settings API.

If a manual one-time override is provided, clearly distinguish it from the saved preference.

## 12.3 Combination performance presentation

Show:

- Combination name.
- Lunch/Dinner.
- Performance classification.
- Average derived rating.
- Serving occurrences.
- Distinct feedback submissions.
- Distinct customers.
- Rating distribution.
- Consistency.
- Recent trend.
- Supporting comments where available.
- Actionable recommendation.

## 12.4 Graphs

Provide meaningful historical performance graphs using actual backend data.

Show serving and feedback counts alongside ratings.

Do not display misleading trend graphs when evidence is insufficient.

Do not fabricate values to fill missing historical periods.

## 12.5 Filters

Provide a Lunch/Dinner filter rather than creating separate duplicate dashboards.

Keep the interface consistent with the existing owner portal.

Use existing UI conventions and reusable components.

# 13. Non-Functional Requirements

- Preserve mess-level tenant isolation.
- Prevent cross-mess feedback or suggestion leakage.
- Preserve existing Dish Intelligence behaviour.
- Preserve existing Overall Meal Intelligence behaviour.
- Avoid unnecessary database queries and N+1 loading.
- Keep calculations deterministic and testable.
- Handle missing or insufficient evidence safely.
- Maintain backward compatibility with existing API consumers where practical.
- Do not make unnecessary changes to unrelated modules.
- Keep frontend and backend responsibilities clearly separated.

# 14. Implementation Phases

**Important development rule: Implement one phase at a time.**

Do not ask Claude to implement all phases in one task.

After completing each phase:

1. Review changed files.
2. Run the relevant tests.
3. Run required build/type/lint checks.
4. Review the actual Git diff.
5. Confirm no unrelated changes.
6. Commit the completed milestone.
7. Push the feature branch when appropriate.
8. Report the result and wait for approval before starting the next phase.

## Phase 0 — Technical Audit and Preparation

**Status: Completed — read-only audit performed on 2026-12-03.**

The audit verified:

- Historical menu and dish immutability.
- Feedback-to-menu-to-dish attribution.
- Dish-specific comment validation.
- Existing observation structure.
- Combination identity feasibility.
- Current analysis-period calculation.
- Run lifecycle and database uniqueness.
- Historical analytics availability.
- Shared Gemini request architecture.
- Existing frontend component reuse.

The audit identified the following high-priority implementation safeguards:

- Distinct feedback counting.
- Null handling for the new Gemini response field.
- `INSUFFICIENT_DATA` run status.
- Independent category statuses.

The full audit report should remain available as a technical reference during development.

## Phase 1 — Backend Foundation and Combination Calculations

**Status: Completed — commit `75e4e43`.**

Implement the deterministic foundation first.

Scope:

- Combination identity and canonical ordering.
- Combination observation grouping.
- Distinct menu occurrence counting.
- Distinct feedback counting.
- Distinct customer counting.
- Derived combination ratings.
- Rating distribution.
- Consistency calculations.
- Lunch/Dinner separation.
- Supporting dish variation calculations.
- MealOption context.
- Overall and dish-specific comment attribution.
- Combination eligibility thresholds.
- Unit tests for calculations and edge cases.

Do not integrate Gemini or build the complete frontend in this phase.

**Completion requirement:** All calculations must be deterministic, correctly tested and independent of AI output.

## Phase 2 — Dynamic Analysis Period and Run Lifecycle

**Status: Completed — commit `9b18701`.**

Implement:

- Saved `analysisPeriodDays` setting.
- Default value of 7 days.
- Supported values 7, 15 and 30.
- Shared analysis-period resolver.
- Yesterday-based completed-day date calculation.
- Equal-length previous comparison window.
- Scheduler use of saved preference.
- Manual trigger use of saved preference.
- Optional manual override without saving it.
- `INSUFFICIENT_DATA` run status.
- Independent category statuses and skip reasons.
- Safe reanalysis of insufficient periods.
- Tests for period calculations, concurrency and run lifecycle.

All three intelligence categories must share the same period in each run.

**Completion requirement:** Period and run lifecycle tests pass without breaking existing scheduled or manual analysis.

## Phase 3 — Gemini Context, Response and Persistence Integration

**Status: Completed — commit `83468a4`. The configured model ID `gemini-3.1-flash-lite` was verified against the official Google AI documentation; no live API call was made, so the live Gemini path is not claimed as verified.**

Before live integration, verify the configured Gemini model.

Implement:

- Combination evidence in `MenuFeedbackAiContext`.
- One shared Gemini request for all eligible categories.
- Updated response contract.
- Combination suggestion DTO/record.
- Combination suggestion entity and repository.
- Dish-name snapshots.
- Combination ID whitelist validation.
- Duplicate and unknown ID rejection.
- Missing optional response field handling.
- Transactional persistence.
- Independent category outcome handling.
- Tests for partial eligibility and complete failure cases.

Do not introduce additional Gemini requests.

**Completion requirement:** Existing Dish Intelligence and Overall Meal Intelligence continue working, and combination suggestions can be validated and persisted safely.

## Phase 4 — Backend API and Historical Analytics

**Status: Completed — commits `cd9b69c` and `53ee1d6`.**

Implement:

- API support for combination suggestions.
- Per-category statuses.
- Insufficient-data explanations.
- Historical combination statistics.
- Rating distributions.
- Serving and feedback counts.
- Recent-versus-previous comparison.
- Lunch/Dinner filtering support.
- Historical graph data.
- Tenant-isolation tests.

Historical statistics must remain independent of the selected AI analysis period.

**Completion requirement:** API responses expose real, correctly attributed analytical data.

## Phase 5 — Frontend Dashboard and Owner Settings

**Status: Completed — commits `c0eeeb6` (5a, frontend API foundation), `8d5ed34` (5b, analysis period settings), `2675d1a` (5c, dashboard integration) and `0d7f469` (5d, one-time manual override).**

Implement:

- Unified three-category dashboard.
- Mount Overall Meal Intelligence suggestions.
- Menu Combination Intelligence section.
- Owner-controlled analysis-period setting.
- Saved preference display.
- Optional manual override UI if supported.
- Lunch/Dinner filter.
- Combination recommendation presentation.
- Evidence and performance statistics.
- Insufficient-data and no-actionable-suggestion states.
- Historical graphs.
- Comment attribution display.

Do not perform an unrelated UI redesign.

**Completion requirement:** All three categories work together in the owner interface and display accurate backend data.

## Phase 6 — Integration Testing and Regression Verification

**Status: Completed — verified by the read-only Phase 6 audit against the implementation and existing test evidence. No separate code commit; Phase 6 produced no implementation changes. The live Gemini path was not exercised. The two pre-existing baseline test failures noted at the time have since been resolved and are recorded under the Final Release Closure section.**

Perform complete verification.

Required checks include:

- Combination identity and swapped pair ordering.
- Empty Sabji slots.
- Distinct feedback counting.
- Distinct menu counting.
- Distinct customer counting.
- Overall versus dish-specific comment attribution.
- Lunch/Dinner separation.
- Supporting dish variations.
- HALF/FULL context.
- Configurable period behaviour.
- Manual override behaviour.
- Insufficient-period reanalysis.
- Independent category eligibility.
- Single Gemini request.
- Missing Gemini response field handling.
- Suggestion persistence.
- Historical graph accuracy.
- Tenant isolation.
- Existing Dish Intelligence regression tests.
- Existing Overall Meal Intelligence regression tests.

Run backend tests, frontend lint/build/type checks as applicable.

Test schema changes using a safe local/test database.

**Completion requirement:** All required tests pass, existing functionality remains intact, and no unresolved critical defects remain.

## Phase 7 — Final Review, Documentation and Release

**Status: Completed — pull request #76 opened, reviewed, merged into `main` as `8742f1f`, and deployed to production on 2026-12-06. Production schema verification and a production smoke test are recorded below. Live Gemini production execution was intentionally not triggered.**

- Review the complete implementation diff. — Done.
- Verify all implementation phases are committed. — Done; every phase commit below is an ancestor of `main`.
- Verify the feature branch is pushed. — Done.
- Open or update the pull request. — Done; pull request #76, `feat: add menu combination intelligence`.
- Review the pull request changes. — Done; 160 files, +21,177 / −836, 14 commits.
- Run final verification against the merge candidate. — Done; see the Final Release Closure section.
- Merge into `main` after successful verification. — Done; merge commit `8742f1f`.
- Confirm the merged commit and remote branch state. — Done; the pull request head `8a28413a` is an ancestor of `main`.
- Update relevant project documentation. — Done; this document, the root `README.md`, `client/README.md` and `postman/README.md`.
- Provide a final implementation summary and test report. — Done; see the Final Release Closure section.

Do not claim a push or merge succeeded without verifying the Git result.

## Phase 7 — Final Release Closure

### Release summary

Menu Combination Intelligence is released. The feature was developed on `feature/menu-combination-intelligence` across fourteen milestone commits, merged into `main` through pull request #76 and deployed to the Render-hosted production environment on 2026-12-06.

### Merge and deployment confirmation

| Item | Verified value |
| --- | --- |
| Pull request | #76 — `feat: add menu combination intelligence` |
| Merge commit on `main` | `8742f1f` — "Merge pull request #76 from saurabhdixit03/feature/menu-combination-intelligence" |
| Pull request head | `8a28413a`, confirmed an ancestor of `main` |
| Frontend deployment | Render deployment completed |
| Backend deployment | Render deployment completed, backend startup succeeded, service reported live |
| Production database | Aiven MySQL 8.4.11, database `defaultdb` |
| Schema management | Hibernate `spring.jpa.hibernate.ddl-auto=update`; the project uses no migration framework |

### Production database verification

Verified against the production database after deployment:

- `INSUFFICIENT_DATA` is present in the `menu_intelligence_analysis_runs.status` enum.
- All six category status and skip-reason columns exist on `menu_intelligence_analysis_runs`.
- `mess_settings.analysis_period_days` exists.
- `menu_intelligence_combination_suggestions` was created with its expected columns, indexes and foreign keys.
- Existing production analysis data was preserved.

### Available smoke-test evidence

Owner login and the Menu Insights page were manually verified in production. The backend logs showed a successful startup, and Render confirmed the service was live.

### Outstanding verification limitations

- **Live Gemini production execution is unverified.** It was intentionally not triggered because production does not yet hold sufficient real feedback evidence. No artificial feedback was generated and no API quota was consumed. `MenuIntelligenceGeminiIT` remains the only test that exercises the real Gemini endpoint, and it still requires a valid `GEMINI_API_KEY`, the exact local `smart_mess` database and an unused analysis period.
- **Two non-blocking Spring configuration warnings were observed during the production startup and remain unresolved.** They are pre-existing and are unrelated to this feature:
  - A custom `AuthenticationProvider` is registered in `SecurityConfig` without a matching `UserDetailsService`, so Spring Security reports the default authentication configuration as overridden.
  - `spring.jpa.open-in-view` is not configured anywhere and therefore keeps its Spring Boot default of `true`, which Spring warns about.

### Final known issues and follow-up items

- The two Spring configuration warnings above are documented rather than fixed. Fixing them is outside the scope of this feature and would change application configuration.
- The backend CI job packages the application with `-DskipTests`, so the backend test suite is not enforced by GitHub Actions. The suites are run locally before merging.
- `client/src/features/customer/menu/pages/MenuPage.tsx` carries pre-existing lint errors that are unrelated to this feature and are not touched by it.

### Final acceptance criteria status

Acceptance criterion 25 is now satisfied: the feature was committed, pushed and merged through the agreed GitHub workflow. All 25 criteria are implemented. Criterion 24 is satisfied by the local test evidence recorded in the closure report. The live Gemini path of criteria 18 to 20 is implemented and unit-tested, but a live production execution remains outstanding for the reason given above.

# 15. GitHub and Version Control Requirements

GitHub is part of the required development workflow.

Do not treat commits, pushes and merges as optional cleanup.

## Branch strategy

Use a dedicated feature branch, for example:

`feature/menu-combination-intelligence`

Do not implement this feature directly on `main`.

Before beginning:

- Check the current branch.
- Check the working tree.
- Preserve any unrelated uncommitted work.
- Confirm the feature branch is based on the latest appropriate `main`.

## Commit strategy

Create meaningful commits at respectable completed milestones.

Suggested commit milestones:

1. Phase 1 — combination calculation foundation.
2. Phase 2 — configurable analysis period and run lifecycle.
3. Phase 3 — Gemini integration and persistence.
4. Phase 4 — API and historical analytics.
5. Phase 5 — frontend dashboard and settings.
6. Phase 6 — integration fixes, if any.
7. Phase 7 — final documentation and release preparation, if changes warrant a separate commit.

Use clear conventional commit messages, for example:

`feat: add menu combination intelligence calculations`

`feat: add configurable menu intelligence analysis periods`

`feat: integrate combination suggestions with Gemini`

`feat: expose combination analytics APIs`

`feat: add menu combination intelligence dashboard`

Do not create empty or meaningless commits.

## Push and merge strategy

- Push the feature branch after meaningful completed milestones, not after every tiny edit.
- Verify remote push success.
- Keep `main` stable.
- Use a pull request for the completed feature.
- Review the PR and ensure all checks pass before merging.
- Merge only after final verification and approval.
- Confirm the resulting `main` commit and remote state.

Claude must report actual branch, commit, push, PR and merge results.

Never assume these actions succeeded just because a command was attempted.

# 16. Explicitly Out of Scope for Version 1

Do not implement:

- Hypothetical or never-served combination predictions.
- Single-Sabji combination analysis.
- Fuzzy dish-name matching.
- Automatic merging of duplicate dish records.
- A separate feedback form.
- A new overall meal rating.
- A separate Gemini model or service.
- A separate scheduler or manual trigger.
- Multiple Gemini requests per analysis run.
- Forced AI suggestions for every eligible combination.
- Dish deletion functionality.
- Unrelated frontend redesigns.
- Unnecessary architectural refactoring.
- Arbitrary fixed percentage weights between Sabji and supporting fields.

# 17. Acceptance Criteria

The feature is considered complete only when:

1. Owners can save a 7, 15 or 30-day analysis preference.
2. Scheduled and manual analysis use the saved preference by default.
3. Manual overrides do not modify the saved preference.
4. All three intelligence categories share one analysis period per run.
5. Current and previous periods are dynamically calculated, equal-length and non-overlapping.
6. Sabji combinations are order-independent.
7. Lunch and Dinner are analysed independently.
8. Supporting dishes are treated as secondary analytical dimensions.
9. Combination feedback counts use distinct feedback IDs.
10. Serving occurrences use distinct menu IDs.
11. Customer counts use distinct customer IDs.
12. Derived combination ratings are not mislabelled as submitted overall meal ratings.
13. Overall and dish-specific comments retain correct attribution.
14. Existing Dish Intelligence remains unchanged in behaviour.
15. Insufficient combinations do not receive fabricated recommendations.
16. Previously insufficient periods can be reanalysed when new data arrives.
17. All three intelligence categories have independent statuses and eligibility.
18. One Gemini request supports all eligible categories.
19. Combination suggestions are validated against backend-generated IDs.
20. Suggestions and their dish-name snapshots persist correctly.
21. Historical graphs use actual historical data independently of the selected analysis period.
22. Owners can see meaningful evidence behind recommendations.
23. Tenant isolation is preserved.
24. Existing tests and new tests pass.
25. The feature is committed, pushed and merged through the agreed GitHub workflow.

## 17.1 Acceptance criteria evidence

The status below is recorded from the actual implementation, the test evidence and the production verification, not from the plan alone.

| # | Status | Evidence |
| --- | --- | --- |
| 1 | Implemented and verified | `AnalysisPeriodResolver` supports exactly 7, 15 and 30 days and defaults to 7. `PUT /api/settings/analysis-period` persists the preference on the mess settings record. Covered by `AnalysisPeriodResolverTest` (14) and `SupportedAnalysisPeriodValidatorTest` (4). |
| 2 | Implemented and verified | The scheduler and the manual trigger both resolve the period through the same `AnalysisPeriodResolver`, which reads the saved preference. Covered by `MenuIntelligenceSchedulerTest` (5). |
| 3 | Implemented and verified | `AnalysisPeriodResolver.resolvePeriodDays` only reads the saved preference and never writes it, so an override is never persisted. Covered by `analysisPeriodOverride.test.ts` (10) and the controller regression test `shouldForwardOneTimePeriodOverrideToTriggerService`. |
| 4 | Implemented and verified | The period is resolved once per run and carried on the shared intelligence context used by all three categories. Covered by `IntelligenceCategoryEligibilityServiceTest` (7). |
| 5 | Implemented and verified | The current window ends on the last completed day in the configured time zone, the previous window has the same length and the two never overlap. Covered by `AnalysisPeriodResolverTest` (14) and `HistoricalAnalysisWindowTest` (7). |
| 6 | Implemented and verified | Combination identity uses the canonical sorted dish IDs, so the pair order does not matter. The original slot roles are preserved separately in the dish snapshot. Covered by `MenuCombinationCalculatorTest` (31). |
| 7 | Implemented and verified | The meal session is part of the combination key, so lunch and dinner are separate analytical contexts. Covered by `MenuCombinationCalculatorTest` (31). |
| 8 | Implemented and verified | Supporting dish variations and the MealOption context are computed as supporting dimensions only and never influence identity or eligibility. `MenuCombinationEligibilityEvaluator` reads primary metrics only. |
| 9 | Implemented and verified | Feedback submissions are counted from a distinct feedback identifier set, never from observation rows. Covered by `MenuCombinationCalculatorTest` (31). |
| 10 | Implemented and verified | Serving occurrences are counted from distinct menu identifiers, so several customers rating one menu count once. Covered by `MenuCombinationCalculatorTest` (31). |
| 11 | Implemented and verified | Customers are counted from a distinct customer identifier set. Covered by `MenuCombinationCalculatorTest` (31). |
| 12 | Implemented and verified | The derived combination rating is documented and labelled as the mean of the two primary Sabji ratings, never as a customer-submitted overall meal rating. The application collects no overall meal rating. |
| 13 | Implemented and verified | Overall meal comments and pair dish comments are read from separate columns and reported separately, so the attribution is never lost. Covered by `FeedbackCommentProcessorTest` (4) and `MenuCombinationCalculatorTest` (31). |
| 14 | Implemented and verified | Dish Intelligence behaviour is unchanged; the existing dish intelligence regression tests still pass. Covered by `DishIntelligenceCalculatorTest` (5) and `MenuIntelligenceServiceImplTest` (25). |
| 15 | Implemented and verified | Only combinations that pass the configured thresholds are offered to the model, and the validator rejects any suggestion that references a combination the backend did not supply. Covered by `MenuCombinationEligibilityEvaluatorTest` (6) and `MenuFeedbackAiResponseValidatorTest` (21). |
| 16 | Implemented and verified | A failed or insufficient-data run is reused, and its stale suggestions are deleted before the retry, while a successful or running period stays protected. Covered by `MenuIntelligenceRunServiceTest` (11) and `MenuIntelligenceSuggestionPersistenceServiceTest` (21). |
| 17 | Implemented and verified | Each category keeps its own status and skip reason, and the three are evaluated independently. A run with no eligible category is recorded as `INSUFFICIENT_DATA` without calling the model. Covered by `IntelligenceCategoryEligibilityServiceTest` (7). |
| 18 | Implemented, not verified against the live API | Exactly one Gemini call site exists in the backend, and one request carries the evidence for all eligible categories. Covered by `MenuFeedbackAiProcessingServiceTest` (7). The live production execution is still outstanding. |
| 19 | Implemented, not verified against the live API | Combination suggestions are validated against a backend-generated whitelist; an unknown ID and a duplicate ID are both rejected. Covered by `MenuFeedbackAiResponseValidatorTest` (21). The live production execution is still outstanding. |
| 20 | Implemented, not verified against the live API | Suggestions and their dish-name snapshot are saved in one transaction, so a run is never left partially persisted. Covered by `MenuIntelligenceSuggestionPersistenceServiceTest` (21). The live production execution is still outstanding. |
| 21 | Implemented and verified | The historical window is resolved independently of the selected analysis period, and months without data are omitted rather than reported as zero. Covered by `HistoricalAnalysisWindowTest` (7) and `MenuCombinationAnalyticsServiceTest` (8). |
| 22 | Implemented and verified | The owner interface shows the evidence behind every recommendation: rating distribution, consistency, supporting dish variations, meal option breakdown and the attributed comments. Covered by `StatisticsAnalyticsRender.test.tsx` (6) and `MenuInsightsRender.test.tsx` (7). |
| 23 | Implemented and verified | The tenant is resolved from the authenticated account and never from the request body, and every query and persisted row is scoped to that mess. All eleven menu intelligence endpoints require the `OWNER` role. Covered by `MenuIntelligenceCombinationControllerTest` (13). |
| 24 | Implemented and verified | The backend suite runs 282 tests with no failures, errors or skips. The menu intelligence frontend suite runs 125 tests across 11 files with no failures. The TypeScript build and the scoped ESLint run are clean. |
| 25 | Implemented and verified | The feature was committed across fourteen milestone commits, pushed, and merged into `main` through pull request #76 as merge commit `8742f1f`. |

---

# 18. Development Execution Instructions

This document is the source of truth for the feature's business rules, architecture expectations, scope and acceptance criteria.

Claude Code must work **phase by phase, never all at once**.

At the beginning of each phase:

1. Read this complete requirements document.
2. Inspect the relevant current implementation.
3. Identify the exact files and changes required for the current phase.
4. Check dependencies on completed phases.
5. Implement only the current phase.
6. Run the required tests and verification.
7. Review the Git diff and report changed files.
8. Commit and push at the appropriate completed milestone.
9. Stop and wait for approval before beginning the next phase.

If an implementation detail conflicts with this document or a new technical risk is discovered, stop and report the issue before making an architectural decision.

Do not silently change approved business rules.

Do not skip tests or claim success without actual verification.

**The priority is correctness, maintainability, reliable historical data and safe incremental delivery — not completing everything in one large AI-generated change.**