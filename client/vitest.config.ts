import { defineConfig } from "vitest/config";
import path from "node:path";

/**
 * Vitest covers the pure formatting and mapping helpers, and the
 * server side rendering of the menu insights components.
 *
 * The configuration deliberately does not enable a DOM environment.
 * The rendering check uses react-dom/server, so it verifies the
 * produced markup without pulling in testing-library or jsdom.
 */
export default defineConfig({
  resolve: {
    alias: {
      "@": path.resolve(__dirname, "./src"),
    },
  },

  test: {
    environment: "node",
    include: ["src/**/*.test.ts", "src/**/*.test.tsx"],
  },
});
