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
    `${API_BASE_URL}/api/appsumo/license/link/start`,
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
    `${API_BASE_URL}/api/appsumo/license`,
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
    `${API_BASE_URL}/api/appsumo/license/link/pending`,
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
    `${API_BASE_URL}/api/appsumo/license/link/confirm`,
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
 * Claims the licence of a customer who activated it on AppSumo.
 *
 * The request is sent with credentials, because the handoff token
 * travels in an HttpOnly cookie that the backend issued when AppSumo
 * redirected the browser to the callback. The token is never read by
 * a script, so it cannot be presented by anyone but the browser that
 * received it.
 *
 * The claim is called after the customer has signed up or logged in,
 * so the licence is linked to the account of the person who
 * authenticated.
 */
export async function claimAppSumoLicense(): Promise<AppSumoLicense> {
  const token = getAccessToken();

  const response = await fetch(
    `${API_BASE_URL}/api/appsumo/license/link/claim`,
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

  const data: ApiResponse<AppSumoLicense> = await response.json();

  if (!response.ok) {
    throw new Error(
      data.message || "Unable to link the AppSumo licence."
    );
  }

  return data.data;
}
