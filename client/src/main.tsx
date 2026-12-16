import { StrictMode } from "react";
import { createRoot } from "react-dom/client";

import { Toaster } from "sonner";

import "./index.css";
import App from "./App.tsx";

import {
  captureHandoffToken,
} from "@/features/owner/license/utils/appsumoHandoff";

/*
 * The AppSumo handoff token is captured before the application is
 * rendered.
 *
 * <p>It has to be captured here, because a customer who already has
 * an account arrives on the signup page and goes to the login page
 * instead. React Router does not carry a URL fragment across such a
 * navigation, so a token that was only read at the moment of the
 * claim would be lost.
 *
 * <p>The capture also removes the fragment from the address bar, so
 * the token never sits in the address bar of a screen that could be
 * shared or screenshotted.
 */
captureHandoffToken(window.location, window.history);

createRoot(
  document.getElementById("root")!
).render(
  <StrictMode>
    <App />

    <Toaster
      position="top-right"
      duration={4000}
      visibleToasts={3}
      offset={{
        top: 80,
        right: 24,
      }}
      mobileOffset={{
        top: 72,
        right: 16,
        left: 16,
      }}
      richColors
    />
  </StrictMode>
);