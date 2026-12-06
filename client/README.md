# Smart Mess Client

The owner and customer front end for Smart Mess, built with React, TypeScript and Vite.

## Menu Insights

The owner dashboard has a **Menu Insights** section with two directly navigable pages. The old `menu-intelligence` route redirects to the statistics page, so existing links still work.

| Route | Page | Contents |
| --- | --- | --- |
| `/owner/menu-insights` | Statistics & Analytics | Recorded menu performance, feedback and historical trends. |
| `/owner/menu-insights/ai` | AI Intelligence | AI-generated observations and recommendations for the dish, overall meal and combination categories. |

The statistics page reads the combination analytics and the dish statistics. The AI page reads the AI suggestions and the per-category analysis status. It is worth understanding that the two pages are populated by different paths.

| Source | Endpoint | Contents |
| --- | --- | --- |
| `dishes` | `GET /api/menu-intelligence/dishes` | Per-dish rating intelligence, including the `aiSuggestion` field attached to each dish. |
| `overview` | `GET /api/menu-intelligence/overview` | The latest successful analysis run and the suggestions it produced. |
| `combinations` | `GET /api/menu-intelligence/combinations` | The combination suggestions of the latest successful run. |
| `categories` | `GET /api/menu-intelligence/categories` | The per-category status and skip reason of the latest finished run. |

**Generate AI Insights** calls `POST /api/menu-intelligence/analyze`, then refreshes the loaded sources. The button is disabled while a run is in progress, and the page shows an "AI is analyzing your menu and customer feedback" status message for the duration.

Overall-meal suggestions, which are not tied to a single dish, are rendered by `OverallMenuSuggestions` from the `overview` response. Dish-specific suggestions are rendered per dish from the `dishes` response. Combination suggestions are rendered from the `combinations` response. Each AI category has a subject selector, so the owner can switch between the available recommendations.

The AI feature lives in the backend. It is powered by Spring AI with Google Gemini, is disabled by default and is enabled by setting `spring.ai.model.chat=google-genai` on the server. When it is disabled, the analyze endpoint responds with `503` and the page reports that AI menu analysis is currently unavailable. See the Postman README for the full backend implementation details.

## Expanding the ESLint configuration

If you are developing a production application, we recommend updating the configuration to enable type-aware lint rules:

```js
export default defineConfig([
  globalIgnores(['dist']),
  {
    files: ['**/*.{ts,tsx}'],
    extends: [
      // Other configs...

      // Remove tseslint.configs.recommended and replace with this
      tseslint.configs.recommendedTypeChecked,
      // Alternatively, use this for stricter rules
      tseslint.configs.strictTypeChecked,
      // Optionally, add this for stylistic rules
      tseslint.configs.stylisticTypeChecked,

      // Other configs...
    ],
    languageOptions: {
      parserOptions: {
        project: ['./tsconfig.node.json', './tsconfig.app.json'],
        tsconfigRootDir: import.meta.dirname,
      },
      // other options...
    },
  },
])
```

You can also install [eslint-plugin-react-x](https://github.com/Rel1cx/eslint-react/tree/main/packages/plugins/eslint-plugin-react-x) and [eslint-plugin-react-dom](https://github.com/Rel1cx/eslint-react/tree/main/packages/plugins/eslint-plugin-react-dom) for React-specific lint rules:

```js
// eslint.config.js
import reactX from 'eslint-plugin-react-x'
import reactDom from 'eslint-plugin-react-dom'

export default defineConfig([
  globalIgnores(['dist']),
  {
    files: ['**/*.{ts,tsx}'],
    extends: [
      // Other configs...
      // Enable lint rules for React
      reactX.configs['recommended-typescript'],
      // Enable lint rules for React DOM
      reactDom.configs.recommended,
    ],
    languageOptions: {
      parserOptions: {
        project: ['./tsconfig.node.json', './tsconfig.app.json'],
        tsconfigRootDir: import.meta.dirname,
      },
      // other options...
    },
  },
])
```

## React Compiler

The React Compiler is not enabled on this template because of its impact on dev & build performances. To add it, see [this documentation](https://react.dev/learn/react-compiler/installation).

# React + TypeScript + Vite

This template provides a minimal setup to get React working in Vite with HMR and some ESLint rules.

Currently, two official plugins are available:

- [@vitejs/plugin-react](https://github.com/vitejs/vite-plugin-react/blob/main/packages/plugin-react) uses [Oxc](https://oxc.rs)
- [@vitejs/plugin-react-swc](https://github.com/vitejs/vite-plugin-react/blob/main/packages/plugin-react-swc) uses [SWC](https://swc.rs/)

## React Compiler

The React Compiler is not enabled on this template because of its impact on dev & build performances. To add it, see [this documentation](https://react.dev/learn/react-compiler/installation).

## Expanding the ESLint configuration

If you are developing a production application, we recommend updating the configuration to enable type-aware lint rules:

```js
export default defineConfig([
  globalIgnores(['dist']),
  {
    files: ['**/*.{ts,tsx}'],
    extends: [
      // Other configs...

      // Remove tseslint.configs.recommended and replace with this
      tseslint.configs.recommendedTypeChecked,
      // Alternatively, use this for stricter rules
      tseslint.configs.strictTypeChecked,
      // Optionally, add this for stylistic rules
      tseslint.configs.stylisticTypeChecked,

      // Other configs...
    ],
    languageOptions: {
      parserOptions: {
        project: ['./tsconfig.node.json', './tsconfig.app.json'],
        tsconfigRootDir: import.meta.dirname,
      },
      // other options...
    },
  },
])

```

You can also install [eslint-plugin-react-x](https://github.com/Rel1cx/eslint-react/tree/main/packages/plugins/eslint-plugin-react-x) and [eslint-plugin-react-dom](https://github.com/Rel1cx/eslint-react/tree/main/packages/plugins/eslint-plugin-react-dom) for React-specific lint rules:

```js
// eslint.config.js
import reactX from 'eslint-plugin-react-x'
import reactDom from 'eslint-plugin-react-dom'

export default defineConfig([
  globalIgnores(['dist']),
  {
    files: ['**/*.{ts,tsx}'],
    extends: [
      // Other configs...
      // Enable lint rules for React
      reactX.configs['recommended-typescript'],
      // Enable lint rules for React DOM
      reactDom.configs.recommended,
    ],
    languageOptions: {
      parserOptions: {
        project: ['./tsconfig.node.json', './tsconfig.app.json'],
        tsconfigRootDir: import.meta.dirname,
      },
      // other options...
    },
  },
])

```
