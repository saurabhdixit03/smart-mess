import { useCallback, useState } from "react";

import {
  AppSumoClaimError,
  claimAppSumoLicense,
} from "../api/licenseApi";

import {
  takePendingHandoffToken,
} from "../utils/appsumoHandoff";

/**
 * The outcome of an AppSumo claim.
 *
 * The three outcomes have to be told apart. A claim that linked the
 * licence is a success. A claim that found no activation is nothing
 * to report, because the customer did not arrive from AppSumo. A
 * claim that failed is a failure the customer has to hear about, and
 * it used to be swallowed silently.
 */
export type AppSumoClaimOutcome =
  | "linked"
  | "absent"
  | "failed";

/**
 * Claims an AppSumo licence that was activated on AppSumo.
 *
 * The customer arrives from AppSumo, signs up or logs in, and the
 * licence is linked to the account they authenticated with.
 *
 * The backend refuses a claim that found no activation with a 400
 * and a message about the activation not being found. That is not an
 * error the customer has to see, because it means the customer did
 * not come from AppSumo. Every other failure is reported.
 *
 * The token is taken from the address bar once. The token was
 * captured when the application started, and it is handed out once,
 * so a second call finds nothing. React StrictMode mounts a
 * component twice, and a customer who signs in twice would otherwise
 * present the same token twice. The backend refuses a second claim
 * of the same token, so the second attempt has to be turned into an
 * absent activation rather than a failure the customer is shown.
 */
export async function claimAppSumoLicenseIfPresent(): Promise<AppSumoClaimOutcome> {
  const handoffToken = takePendingHandoffToken();

  if (!handoffToken) {
    /*
     * There is no activation to claim. The customer did not arrive
     * from AppSumo, or the activation was already claimed.
     */
    return "absent";
  }

  try {
    await claimAppSumoLicense(handoffToken);

    return "linked";

  } catch (error) {
    /*
     * The activation was absent. The backend answers a claim that
     * found no activation with a 400, because there was no token to
     * identify a flow.
     *
     * <p>Several refusals carry that status, so the message decides
     * as well. A claim that found no activation says so, and a claim
     * that was refused for another reason does not. The message is
     * only compared, never shown.
     */
    if (
      error instanceof AppSumoClaimError &&
      error.status === 400 &&
      error.message.includes("could not be found")
    ) {
      return "absent";
    }

    /*
     * The claim failed for a reason the customer has to hear about.
     * The message of the failure is safe, because the backend never
     * puts a licence key or a token into a response.
     *
     * <p>The failure is logged, because it used to be swallowed and
     * left no trace at all. The message is logged and nothing else.
     */
    console.error(
      "The AppSumo licence could not be linked.",
      error instanceof Error ? error.message : error
    );

    return "failed";
  }
}

export function useClaimAppSumoLicense() {
  const [claiming, setClaiming] = useState(false);

  const [error, setError] = useState<string | null>(
    null
  );

  /*
   * The claim is stable, so that it can be used as the dependency of
   * an effect. A claim that changed identity on every render would
   * make such an effect run again on every render.
   */
  const claim = useCallback(async (): Promise<AppSumoClaimOutcome> => {
    try {
      setClaiming(true);
      setError(null);

      const outcome = await claimAppSumoLicenseIfPresent();

      if (outcome === "failed") {
        /*
         * The licence was not linked. The customer has to know, or
         * they will believe that their licence is active.
         */
        setError(
          "Your AppSumo licence could not be linked to this mess. " +
            "Please contact support, or activate the licence again."
        );
      }

      return outcome;

    } finally {
      setClaiming(false);
    }
  }, []);

  return { claim, claiming, error };
}
