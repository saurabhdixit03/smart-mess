import { useState } from "react";

import { claimAppSumoLicense } from "../api/licenseApi";

/**
 * Claims an AppSumo licence that was activated on AppSumo.
 *
 * The customer arrives from AppSumo, signs up or logs in, and the
 * licence is linked to the account they authenticated with.
 *
 * The claim is a no-op when the customer did not come from AppSumo.
 * The backend refuses it with a message about the activation not
 * being found, which is not an error the customer has to see.
 *
 * The function is exported on its own, so that it can be covered
 * without a DOM environment. The frontend test setup deliberately
 * has no DOM and no testing library.
 */
export async function claimAppSumoLicenseIfPresent(): Promise<boolean> {
  try {
    await claimAppSumoLicense();

    return true;
  } catch {
    /*
     * The customer did not arrive from AppSumo, or the activation
     * was already used. Neither is an error the customer has to
     * see, and neither may stop the login or the registration.
     */
    return false;
  }
}

export function useClaimAppSumoLicense() {
  const [claiming, setClaiming] = useState(false);

  const claim = async (): Promise<boolean> => {
    try {
      setClaiming(true);

      return await claimAppSumoLicenseIfPresent();
    } finally {
      setClaiming(false);
    }
  };

  return { claim, claiming };
}
