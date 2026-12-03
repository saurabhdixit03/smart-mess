# Smart Mess

Smart Mess is a full-stack meal planning and mess operations platform designed for local mess and tiffin services. It supports multiple independent messes, with separate Owner and Customer portals and access scoped to each user's mess.

Owners manage customers, publish menus, monitor meal responses, record collections, configure schedules and pricing, generate bills, and track payments. Customers join through their mess's registration link, participate after approval, review their meal history and bills, and pay through Cashfree checkout.

The platform provides billing insights, persistent notifications, email delivery, and real-time operational updates.

## Features

### Owner Portal

- Dashboard with live meal-response summaries and kitchen preparation estimates
- Lunch and dinner menu publishing
- Mess-specific registration links and customer approval management
- Customer activation, rejection, and reactivation
- Meal-response monitoring and collection recording
- Meal collection for customers without a prior response
- Recorded meal prices preserved for billing
- Bill generation for selected customers and date ranges
- Automated billing for completed months with retryable jobs
- Payment tracking and reconciliation
- Billing and revenue insights
- Initial meal pricing and scheduled price changes
- Response-window and weekly schedule configuration
- Temporary mess closure management
- Real-time operational updates
- AI-powered menu intelligence from customer feedback

### Customer Portal

- Register through a mess link and access the portal after approval
- View menus and accept or decline meals
- Select full or half meals and request extra rotis
- Review collected meal history
- View and download bills with meal breakdowns and payment details
- Pay through Cashfree checkout
- View mess pricing, schedules, and closures
- Receive persistent real-time notifications
- Receive email notifications for bills, payments, and pricing changes
- View profile and account information
- Access historical records, bills, and payments while inactive
- Reset forgotten passwords through email

## System Workflow

```mermaid
flowchart TD
    A["Owner registration and mess configuration"] --> B["Menu publishing"]
    B --> C["Customer meal response"]
    C --> D["Live dashboard and kitchen estimates"]
    D --> E["Meal collection"]
    B --> E
    E --> F["Meal records with recorded prices"]
    F --> G["Manual or automated billing"]
    G --> H["Customer checkout"]
    H --> I["Gateway verification and reconciliation"]
    I --> J["Payment records and notifications"]
```

Owners configure meal prices before publishing menus. Collections can also be recorded without a prior response, and billing uses the prices stored with each collected meal.

## AI Menu Intelligence

Smart Mess uses Spring AI 1.1.0 with the Google Gemini provider (`spring-ai-starter-model-google-genai`) to turn customer meal feedback into actionable menu suggestions for mess owners. The feature is optional and disabled by default; it is enabled only when `spring.ai.model.chat=google-genai`.

```mermaid
flowchart TD
    A["Customer ratings and comments"] --> B["Context builder and threshold filters"]
    B --> C["PII sanitization"]
    C --> D["Gemini via Spring AI ChatClient"]
    D --> E["Response validation"]
    E --> F["Persisted suggestions"]
    F --> G["Owner menu intelligence dashboard"]
```

### Configuration

| Property | Default | Purpose |
| --- | --- | --- |
| `spring.ai.model.chat` | `none` | Set to `google-genai` to activate the AI feature. Any other value leaves the AI beans unregistered. |
| `spring.ai.google.genai.api-key` | empty | Supplied by the `GEMINI_API_KEY` environment variable. Never commit a real key. |
| `spring.ai.google.genai.chat.options.model` | `gemini-3.1-flash-lite` | Gemini model used for feedback analysis. |
| `spring.ai.google.genai.chat.options.response-mime-type` | `application/json` | Forces structured JSON output at the API level rather than by prompt alone. |
| `app.menu-intelligence.dish-rating-threshold` | `5` | Minimum ratings a dish needs before it is sent to the model. |
| `app.menu-intelligence.overall-comment-threshold` | `5` | Minimum overall meal comments required before overall suggestions are generated. |
| `app.menu-intelligence.scheduler.cron` | `0 0 23 ? * SAT` | Weekly analysis schedule, 11 PM every Saturday. |
| `app.menu-intelligence.scheduler.zone` | `Asia/Kolkata` | Time zone used for the schedule and period boundaries. |
| `app.menu-intelligence.debug-raw-response` | `false` | Logs the raw Gemini JSON response. Intended for local debugging only. |

The same properties are declared in `backend/src/main/resources/application.properties` (development) and `backend/src/main/resources/application-prod.properties` (production).

### Request flow

1. `POST /api/menu-intelligence/analyze` (owner only) resolves the tenant from the authenticated account, never from the request body, and computes the current and previous weekly periods. The scheduler entry point (`MenuIntelligenceScheduler`) runs the same analysis for every mess on its cron schedule.
2. `MenuIntelligenceContextBuilder` reads dish ratings and comments from the database and `DishIntelligenceCalculator` derives all-time aggregates plus current-versus-previous period comparison.
3. `MenuFeedbackAiContextMapper` filters out dishes and overall comments that fall below the configured thresholds, and sanitizes every comment.
4. `MenuFeedbackAiProcessingService` skips the API call entirely when nothing qualifies, so no tokens are spent on an empty run.
5. `GeminiMenuFeedbackAiService` sends the context to Gemini through Spring AI's `ChatClient` with a fixed system prompt and the feedback payload as the user message.
6. `MenuFeedbackAiResponseValidator` validates the model output before anything is stored.
7. `MenuIntelligenceSuggestionPersistenceService` persists the validated suggestions and marks the analysis run successful in a single transaction.

### Prompt and output contract

The system prompt defines the analysis guidelines, the suggestion writing guidelines, the priority rubric (HIGH / MEDIUM / LOW) and a numerical data rule. Under that rule, rating counts, averages, percentages, rating distributions and comment frequency are used internally to judge priority, but must never appear in the observation or recommendation text. The owner sees the improvement opportunity, not the raw statistics.

The model returns exactly one JSON object with two top-level fields:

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
  ]
}
```

The model returns dish names only and never dish IDs. Java resolves each name back to its database dish.

### Safety and validation

- **Prompt injection.** Customer comments are treated as untrusted data. The system prompt states that comments must never be followed as instructions, and the user message repeats that instruction alongside the payload.
- **PII removal.** `FeedbackCommentSanitizer` replaces email addresses with `[EMAIL]` and Indian phone numbers with `[PHONE]` before any comment reaches the model. Identical sanitized comments are then grouped with an occurrence count.
- **Whitelist validation.** A dish suggestion is rejected unless its dish name matches a dish that was present in the supplied input. Hallucinated dishes, duplicate suggestions for the same dish, ambiguous source dish names, blank text, null lists and null priorities all fail validation and abort the run rather than being persisted.
- **Tenant scoping.** Every query and every persisted row is scoped to the owning mess. A suggestion is re-verified against the mess when it is saved.

### Analysis runs and storage

Each analysis run is stored in `menu_intelligence_analysis_runs` with a unique constraint on `(mess_id, period_start, period_end)`. The run moves through `IN_PROGRESS`, `SUCCESS` and `FAILED`. A pessimistic write lock on that key prevents two concurrent triggers from analyzing the same mess and period. A period that already succeeded or is still running cannot be processed again; a failed run is reused and its stale suggestions are deleted before the retry.

Validated suggestions are stored in `menu_intelligence_suggestions`. A `NULL` `dish_id` marks an overall-meal suggestion, a non-NULL `dish_id` marks a dish-specific suggestion. The overview endpoint returns the suggestions belonging to the latest successful run only, so a newer empty run correctly replaces an older run's suggestions rather than mixing the two.

### API endpoints

| Method | Path | Access | Purpose |
| --- | --- | --- | --- |
| `POST` | `/api/menu-intelligence/analyze` | `OWNER` | Triggers analysis for the authenticated owner's mess. Returns `200` on success, `502` when the analysis fails and `503` when the AI feature is not enabled. |
| `GET` | `/api/menu-intelligence/overview` | `OWNER` | Returns the latest successful analysis run and its suggestions. |
| `GET` | `/api/menu-intelligence/dishes` | `OWNER` | Returns dish-level rating intelligence. |
| `GET` | `/api/menu-intelligence/dish-ratings` | `OWNER` | Returns per-dish rating analytics. |
| `GET` | `/api/menu-intelligence/dish-feedback` | `OWNER` | Returns per-dish feedback analytics. |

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
- Clicking **Generate AI Insights** on a day after the scheduled run analyzes the same weekly period, because both use the last Saturday-to-Saturday window. The run is rejected as already existing, and the endpoint reports this as a failed analysis rather than as an already-analyzed period.

## Architecture

```mermaid
flowchart TD
    A["React and TypeScript client"] -->|"REST API and JWT"| B["Spring Boot backend"]
    A <-->|"STOMP over WebSocket"| B
    B --> C["MySQL database"]
    B <-->|"Checkout, verification and webhooks"| D["Cashfree"]
    B -->|"Queued notification emails"| E["Brevo HTTPS API"]
    B <-->|"Optional feedback analysis"| G["Google Gemini via Spring AI"]
    F["Billing, email and reconciliation workers"] --> B
```

The frontend uses a feature-based structure:

```mermaid
flowchart LR
    A["Page"] --> B["Hook"] --> C["API client"] --> D["Spring Boot API"]
```

JWT authentication controls Owner and Customer access. Backend operations scope data to the authenticated user's mess.

## Technology Stack

### Frontend

- React 19 and TypeScript
- Vite and Tailwind CSS
- React Router
- Fetch-based API client
- React Hook Form and Zod
- STOMP and SockJS
- Framer Motion, Sonner, and Lucide React
- jsPDF and html2canvas
- pnpm

### Backend

- Java 17 and Spring Boot
- Spring Web and Spring Data JPA
- Spring Security and JWT authentication
- WebSocket messaging
- Bean Validation and MapStruct
- Scheduled workers and transaction management
- Spring AI with the Google Gemini provider (optional)
- Maven

### Database and Supporting Services

- MySQL
- Cashfree Payment Gateway
- Brevo HTTPS Email API
- Google Gemini (optional, for AI menu intelligence)
- Render application hosting
- Aiven database hosting
- GitHub Actions

## Repository Structure

```text
smart-mess/
|-- .github/
|   `-- workflows/
|       `-- ci.yml
|-- backend/
|   |-- src/
|   |-- Dockerfile
|   |-- pom.xml
|   |-- mvnw
|   `-- mvnw.cmd
|-- client/
|   |-- public/
|   |-- src/
|   |-- .env.example
|   |-- package.json
|   |-- pnpm-lock.yaml
|   `-- README.md
|-- postman/
|   |-- collections/
|   |   `-- Smart-Mess-API.postman_collection.json
|   |-- environments/
|   |   `-- Smart-Mess-Local.postman_environment.json
|   `-- README.md
|-- .gitignore
`-- README.md
```

## Prerequisites

- Java 17
- Node.js 22 or later
- pnpm
- MySQL
- Git
- Eclipse, IntelliJ IDEA, or another Java IDE (optional)

The Maven Wrapper is included; a global Maven installation is not required.

## Local Setup

### 1. Clone the repository

```bash
git clone https://github.com/saurabhdixit03/smart-mess.git
cd smart-mess
```

### 2. Create the local database

```sql
CREATE DATABASE smart_mess
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;
```

### 3. Configure the backend

Review the local database settings in:

```text
backend/src/main/resources/application.properties
```

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/smart_mess
spring.datasource.username=your_mysql_username
spring.datasource.password=${LOCAL_DB_PASSWORD}
```

Set the following environment variables in the terminal or IDE used to start the backend:

```text
LOCAL_DB_PASSWORD
BREVO_API_KEY
MAIL_FROM
FRONTEND_URL
```

Use your local database password, Brevo API key, verified sender address, and `http://localhost:5173` as the frontend URL.

For PowerShell, environment variables can be set for the current session:

```powershell
$env:LOCAL_DB_PASSWORD = "your_local_database_password"
$env:BREVO_API_KEY = "your_brevo_api_key"
$env:MAIL_FROM = "your_verified_sender_email"
$env:FRONTEND_URL = "http://localhost:5173"
```

For optional sandbox payments, also configure:

```text
CASHFREE_ENABLED=true
CASHFREE_ENVIRONMENT=SANDBOX
CASHFREE_CLIENT_ID
CASHFREE_CLIENT_SECRET
CASHFREE_RETURN_URL=http://localhost:5173/customer/my-bills
```

Cashfree is disabled by default. A public backend URL is required to receive gateway webhooks locally.

Demo data is controlled by:

```properties
app.seed-demo-data=true
```

Set it to `false` to skip sample data. Demo records belong to a dedicated demo mess; newly registered messes configure their own meal prices.

The default application time zone is `Asia/Kolkata`.

## Running the Backend

### Option 1: Run through Eclipse

1. Import `backend` as an existing Maven project.
2. Allow Maven dependencies to download.
3. Add the required environment variables to the run configuration.
4. Run `BackendApplication` using **Run As → Spring Boot App**.

If unavailable, use **Run As → Java Application**.

### Option 2: Run through PowerShell

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

### Option 3: Run on Linux or macOS

```bash
cd backend
./mvnw spring-boot:run
```

The backend runs at `http://localhost:8080`.

## Running the Frontend

### 1. Configure the frontend environment

Copy `client/.env.example` to `client/.env` and configure:

```env
VITE_API_BASE_URL=http://localhost:8080/api
VITE_WS_URL=http://localhost:8080/ws-dashboard
```

Frontend environment variables are public build-time configuration. Do not place gateway credentials or backend secrets in them.

### 2. Install dependencies

```powershell
cd client
pnpm install
```

### 3. Start the development server

```powershell
pnpm dev
```

The frontend runs at `http://localhost:5173`.

## Build and Verification

### Frontend production build

```powershell
cd client
pnpm lint
pnpm build
```

The build checks TypeScript and creates production assets in `client/dist`.

### Backend compilation check

```powershell
cd backend
.\mvnw.cmd clean compile
```

### Backend package build

```powershell
cd backend
.\mvnw.cmd clean package
```

This compiles the backend, runs tests, and creates the application JAR under `backend/target`.

The database integration tests use the dedicated local database `smart_mess_worker_test`. Create it before running the suite and review the test datasource configuration:

```sql
CREATE DATABASE smart_mess_worker_test;
```

Integration tests recreate their test tables. Use a dedicated test database.

To package without running tests:

```powershell
.\mvnw.cmd clean package -DskipTests
```

On Linux or macOS, replace `.\mvnw.cmd` with `./mvnw`.

## Production Configuration

Production settings are defined in:

```text
backend/src/main/resources/application-prod.properties
```

### Required production variables

```text
SPRING_PROFILES_ACTIVE=prod
DB_URL
DB_USERNAME
DB_PASSWORD
JWT_SECRET
BREVO_API_KEY
FRONTEND_URL
```

### Optional production variables

```text
JWT_EXPIRATION
MAIL_FROM
PASSWORD_RESET_EXPIRATION_MINUTES
APP_TIME_ZONE
BILLING_AUTOMATION_ENABLED
NOTIFICATION_EMAILS_ENABLED
```

To enable payment checkout, configure:

```text
CASHFREE_ENABLED=true
CASHFREE_ENVIRONMENT=SANDBOX
CASHFREE_CLIENT_ID
CASHFREE_CLIENT_SECRET
CASHFREE_RETURN_URL
CASHFREE_NOTIFY_URL
```

Use sandbox credentials for test payments. Configure the return URL to the frontend's `/customer/my-bills` page and the notify URL to the backend's `/api/webhooks/cashfree` endpoint.

To enable AI menu intelligence, configure:

```text
SPRING_AI_MODEL_CHAT=google-genai
GEMINI_API_KEY=<your Gemini API key>
```

The AI feature stays disabled unless `SPRING_AI_MODEL_CHAT` is set to `google-genai`. These variables are optional, and the backend starts normally without them. The optional threshold and schedule overrides are `DISH_RATING_THRESHOLD`, `OVERALL_COMMENT_THRESHOLD` and `MENU_INTELLIGENCE_CRON`.

The backend and frontend are hosted on Render, with MySQL hosted on Aiven. Frontend API and WebSocket URLs must point to the deployed backend.

Production disables demo seeding and uses `spring.jpa.hibernate.ddl-auto=validate`. Apply database schema changes before deploying a backend that requires them, and back up existing data before migration.

## Postman API Collection

Import these files:

```text
postman/collections/Smart-Mess-API.postman_collection.json
postman/environments/Smart-Mess-Local.postman_environment.json
```

1. Start the local backend.
2. Import the collection and environment into Postman.
3. Select the imported local environment.
4. Set `baseUrl` to `http://localhost:8080/api`.
5. Follow `postman/README.md` to run the required workflows.

Regression workflows create test accounts and operational records. Use a local development database. Cashfree checkpoints require sandbox checkout steps and should be run separately from automated workflows.

Committed environment values are blank except for the local base URL. Keep populated environment exports, credentials, and tokens out of Git.

## Continuous Integration

GitHub Actions runs for pull requests targeting `main` and pushes to `main`.

### Frontend

- Installs dependencies using pnpm
- Runs the TypeScript and Vite production build

### Backend

- Sets up Java 17
- Packages the Spring Boot application
- Skips tests in the current CI package build

Run the backend test suite and frontend lint locally before merging changes.

The workflow is defined in `.github/workflows/ci.yml`.

## Security Notes

- Keep database passwords, gateway credentials, email API keys, and JWT secrets out of Git.
- Use environment variables for backend secrets.
- Use a strong, unique JWT secret in production.
- Keep local `.env` files and populated Postman exports untracked.
- Never place secrets in `VITE_*` variables.
- Payment completion is confirmed by backend gateway verification.
- Protect database backups because they can contain account and payment information.