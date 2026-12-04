import { defineConfig } from "vitest/config";
import path from "node:path";

/**
 * Vitest is used for the pure formatting and mapping helpers only.
 *
 * The configuration deliberately does not enable a DOM environment,
 * because no component rendering test exists. Adding one would pull
 * in testing-library and jsdom for no benefit.
 */
export default defineConfig({
  resolve: {
    alias: {
      "@": path.resolve(__dirname, "./src"),
    },
  },

  test: {
    environment: "node",
    include: ["src/**/*.test.ts"],
  },
});
