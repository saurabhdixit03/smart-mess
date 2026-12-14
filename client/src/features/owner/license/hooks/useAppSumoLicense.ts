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

  const [confirming, setConfirming] = useState(false);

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
    starting,
    confirming,
    start,
    confirm,
    refresh: load,
  };
}
