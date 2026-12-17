import { getAccessToken } from "@/features/auth/utils/auth.utils";

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL;

type ApiResponse<T> = {
  timestamp: string;
  success: boolean;
  message: string;
  path: string;
  data: T;
};

export type AppSumoLicense = {
  linked: boolean;
  status: string | null;
  tierCode: string | null;
  reconciled: boolean;
  maskedKey: string | null;
};

export type AppSumoPendingLicense = {
  stateId: number;
  maskedKey: string | null;
  status: string | null;
  tier: number | null;
  stagedAt: string | null;
  expiresAt: string | null;
};

/**
 * Starts an AppSumo licence link.
 *
 * The backend answers with a Set-Cookie that carries the opaque
 * correlation ticket. The request must therefore be sent with
 * credentials, otherwise the browser discards the cookie and the
 * AppSumo callback cannot be correlated with this attempt.
 *
 * This is the only request in the application that needs
 * credentials, so the shared fetch wrapper is deliberately left
 * unchanged. The ticket never appears in a response body, so it
 * never reaches the client heap.
 */
export async function startAppSumoLink(): Promise<void> {
  const token = getAccessToken();

  const response = await fetch(
    `${API_BASE_URL}/appsumo/license/link/start`,
    {
      method: "POST",
      headers: {
        ...(token
          ? {
              Authorization: `Bearer ${token}`,
            }
          : {}),
      },
      credentials: "include",
    }
  );

  if (!response.ok) {
    throw new Error("Unable to start the AppSumo linking.");
  }
}

/**
 * The licence of the current mess.
 */
export async function getAppSumoLicense(): Promise<AppSumoLicense> {
  const token = getAccessToken();

  const response = await fetch(
    `${API_BASE_URL}/appsumo/license`,
    {
      method: "GET",
      headers: {
        "Content-Type": "application/json",
        ...(token
          ? {
              Authorization: `Bearer ${token}`,
            }
          : {}),
      },
    }
  );

  const data: ApiResponse<AppSumoLicense> = await response.json();

  if (!response.ok) {
    throw new Error(
      data.message || "Unable to fetch the AppSumo licence."
    );
  }

  return data.data;
}

/**
 * The staged licences of the current owner that can still be
 * confirmed.
 */
export async function getPendingAppSumoLicenses(): Promise<
  AppSumoPendingLicense[]
> {
  const token = getAccessToken();

  const response = await fetch(
    `${API_BASE_URL}/appsumo/license/link/pending`,
    {
      method: "GET",
      headers: {
        "Content-Type": "application/json",
        ...(token
          ? {
              Authorization: `Bearer ${token}`,
            }
          : {}),
      },
    }
  );

  const data: ApiResponse<AppSumoPendingLicense[]> =
    await response.json();

  if (!response.ok) {
    throw new Error(
      data.message || "Unable to fetch the pending AppSumo licences."
    );
  }

  return data.data;
}

/**
 * Confirms a staged licence.
 */
export async function confirmAppSumoLicense(
  stateId: number
): Promise<AppSumoLicense> {
  const token = getAccessToken();

  const response = await fetch(
    `${API_BASE_URL}/appsumo/license/link/confirm`,
    {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...(token
          ? {
              Authorization: `Bearer ${token}`,
            }
          : {}),
      },
      body: JSON.stringify({ stateId }),
    }
  );

  const data: ApiResponse<AppSumoLicense> = await response.json();

  if (!response.ok) {
    throw new Error(
      data.message || "Unable to link the AppSumo licence."
    );
  }

  return data.data;
}

/**
 * The failure of an AppSumo claim.
 *
 * The status is kept, because it tells an absent activation apart
 * from a claim that was refused for another reason. The two have to
 * be told apart: an absent activation is nothing to report, while a
 * refused claim is a failure the customer has to hear about.
 */
export class AppSumoClaimError extends Error {
  readonly status: number;

  constructor(message: string, status: number) {
    super(message);
    this.name = "AppSumoClaimError";
    this.status = status;
  }
}

/**
 * Claims the licence of a customer who activated it on AppSumo.
 *
 * The handoff token travels in the body of the request. It used to
 * travel in a SameSite=None cookie, and the claim is a cross site
 * request, so a browser that blocks third party cookies did not
 * deliver it. The claim was therefore refused before it ever reached
 * the backend, and the licence was never linked.
 *
 * The token is not an authentication credential. The bearer token of
 * the session identifies the caller, and the handoff token only
 * identifies the staged licence that session may claim.
 *
 * The claim is called after the customer has signed up or logged in,
 * so the licence is linked to the account of the person who
 * authenticated.
 */
export async function claimAppSumoLicense(
  handoffToken: string
): Promise<AppSumoLicense> {
  const token = getAccessToken();

  const response = await fetch(
    `${API_BASE_URL}/appsumo/license/link/claim`,
    {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...(token
          ? {
              Authorization: `Bearer ${token}`,
            }
          : {}),
      },
      body: JSON.stringify({ handoffToken }),
    }
  );

  let data: ApiResponse<AppSumoLicense>;

  try {
    data = await response.json();

  } catch {
    /*
     * The response was not JSON. The status still tells what
     * happened, so it is reported with the status.
     */
    throw new AppSumoClaimError(
      "Unable to link the AppSumo licence.",
      response.status
    );
  }

  if (!response.ok) {
    throw new AppSumoClaimError(
      data.message || "Unable to link the AppSumo licence.",
      response.status
    );
  }

  return data.data;
}

/**
 * The result of a resumption of a staged AppSumo licence.
 */
export type AppSumoLicenseResume = {
  handoffToken: string;
  stateId: number;
  expiresAt: string | null;
};

/**
 * Issues a fresh handoff token for a licence that was staged but
 * never claimed.
 *
 * The backend authorises the caller against AppSumo once more, finds
 * the flow that already holds the licence AppSumo returns, and issues
 * the fresh token only for that flow. The AppSumo account is
 * therefore the proof of ownership.
 *
 * The identifier of the flow is optional. A customer has no way of
 * learning it, and the flow is found by the licence.
 */
export async function resumeAppSumoLicense(
  code: string,
  stateId?: number
): Promise<AppSumoLicenseResume> {
  const token = getAccessToken();

  const response = await fetch(
    `${API_BASE_URL}/appsumo/license/link/resume`,
    {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...(token
          ? {
              Authorization: `Bearer ${token}`,
            }
          : {}),
      },
      body: JSON.stringify(
        stateId === undefined ? { code } : { stateId, code }
      ),
    }
  );

  let data: ApiResponse<AppSumoLicenseResume>;

  try {
    data = await response.json();

  } catch {
    throw new AppSumoClaimError(
      "Unable to resume the AppSumo activation.",
      response.status
    );
  }

  if (!response.ok) {
    throw new AppSumoClaimError(
      data.message || "Unable to resume the AppSumo activation.",
      response.status
    );
  }

  return data.data;
}
