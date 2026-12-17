import {
  useCallback,
  useEffect,
  useRef,
  useState,
} from "react";

import {
  confirmAppSumoLicense,
  getAppSumoLicense,
  getPendingAppSumoLicenses,
  startAppSumoLink,
} from "../api/licenseApi";

import type {
  AppSumoLicense,
  AppSumoPendingLicense,
} from "../types/license.types";

/**
 * Reads the outcome of the AppSumo callback from the address bar.
 *
 * <p>The outcome is removed from the address bar, so that a reload of
 * the settings page does not show the message again.
 */
function readOutcome(): string | null {
  const parameters = new URLSearchParams(window.location.search);

  const result = parameters.get("appsumo");

  if (!result) {
    return null;
  }

  parameters.delete("appsumo");

  const query = parameters.toString();

  window.history.replaceState(
    {},
    "",
    window.location.pathname + (query ? `?${query}` : "")
  );

  return result;
}

/**
 * Drives the AppSumo licence of the current mess.
 *
 * The flow is a start, a staging and a confirmation. The start sends
 * the browser to AppSumo, AppSumo calls the backend back and the
 * backend stages the licence, and the owner then confirms it here.
 */
export function useAppSumoLicense() {
  const [license, setLicense] =
    useState<AppSumoLicense | null>(null);

  const [pending, setPending] =
    useState<AppSumoPendingLicense[]>([]);

  const [loading, setLoading] = useState(true);

  const [error, setError] = useState<string | null>(null);

  const [starting, setStarting] = useState(false);

  const [resuming, setResuming] = useState(false);

  const [confirming, setConfirming] = useState(false);

  /*
   * The outcome of the AppSumo callback.
   *
   * <p>The backend sends the browser back to the settings page with
   * the outcome in the query string, because the callback is reached
   * by a browser redirect and the frontend has to be told what
   * happened.
   *
   * <p>It is read once, when the screen is opened, and cleared from
   * the address bar, so that a reload does not show the message
   * again.
   */
  const [outcome] = useState<string | null>(() =>
    readOutcome()
  );

  const requestVersion = useRef(0);

  const load = useCallback((): Promise<void> => {
    const version = ++requestVersion.current;

    return Promise.all([
      getAppSumoLicense(),
      getPendingAppSumoLicenses(),
    ])
      .then(([current, staged]) => {
        if (requestVersion.current !== version) {
          return;
        }

        setLicense(current);
        setPending(staged);
        setError(null);
      })
      .catch((err: unknown) => {
        if (requestVersion.current !== version) {
          return;
        }

        setError(
          err instanceof Error
            ? err.message
            : "Failed to load the AppSumo licence."
        );
      })
      .finally(() => {
        if (requestVersion.current === version) {
          setLoading(false);
        }
      });
  }, []);

  /**
   * Starts a linking attempt.
   *
   * The backend sets the correlation cookie and answers with no
   * content, so there is nothing to read from the response. The
   * browser is sent to the activation page afterwards.
   */
  const start = useCallback(async (): Promise<void> => {
    setStarting(true);
    setError(null);

    try {
      await startAppSumoLink();

      const activationUrl = import.meta.env
        .VITE_APPSUMO_ACTIVATION_URL;

      if (!activationUrl) {
        setError(
          "The AppSumo activation page is not configured. Please contact support."
        );
        return;
      }

      window.location.href = activationUrl;
    } catch (err: unknown) {
      setError(
        err instanceof Error
          ? err.message
          : "Unable to start the AppSumo linking."
      );
    } finally {
      setStarting(false);
    }
  }, []);

  /**
   * Resumes an activation whose handoff credential was lost.
   *
   * <p>The customer is sent to AppSumo again. AppSumo redirects the
   * browser to the backend callback, and the callback reuses the flow
   * that already holds the licence and issues a fresh token for it.
   * The browser then comes back to the frontend with the fresh token
   * in the URL fragment, and the licence is linked.
   *
   * <p>The licence is not staged twice, and no AppSumo licence is
   * touched.
   */
  const resume = useCallback(async (): Promise<void> => {
    setResuming(true);
    setError(null);

    const activationUrl = import.meta.env
      .VITE_APPSUMO_ACTIVATION_URL;

    if (!activationUrl) {
      setError(
        "The AppSumo activation page is not configured. Please contact support."
      );
      setResuming(false);
      return;
    }

    window.location.href = activationUrl;
  }, []);

  /**
   * Confirms a staged licence.
   */
  const confirm = useCallback(
    async (stateId: number): Promise<void> => {
      setConfirming(true);
      setError(null);

      try {
        const linked = await confirmAppSumoLicense(stateId);

        setLicense(linked);

        await load();
      } catch (err: unknown) {
        setError(
          err instanceof Error
            ? err.message
            : "Unable to link the AppSumo licence."
        );
      } finally {
        setConfirming(false);
      }
    },
    [load]
  );

  useEffect(() => {
    void load();

    return () => {
      requestVersion.current += 1;
    };
  }, [load]);

  return {
    license,
    pending,
    loading,
    error,
    outcome,
    starting,
    resuming,
    confirming,
    start,
    resume,
    confirm,
    refresh: load,
  };
}
