import { useState } from "react";

import { useClaimAppSumoLicense } from "@/features/owner/license/hooks/useClaimAppSumoLicense";

import { authApi } from "../api/auth.api";
import { saveOwnerAuthSession } from "../utils/auth.utils";

import type { OwnerLoginRequest } from "../types/auth.types";

import { toast } from "sonner";

export function useOwnerLogin() {
  const [loading, setLoading] = useState(false);

  const [error, setError] =
    useState<string | null>(null);

  const { claim } = useClaimAppSumoLicense();

  const login = async (
    payload: OwnerLoginRequest
  ) => {
    try {
      setLoading(true);
      setError(null);

      const response =
        await authApi.login(payload);

      saveOwnerAuthSession(response.data);

      /*
       * The customer may have arrived from AppSumo with a licence
       * that is waiting to be linked. The licence is linked to the
       * account that just signed in.
       *
       * <p>The handoff token is taken from the address bar and sent
       * in the body of the claim. It is taken once, so a repeated
       * sign in does not present the same token twice.
       *
       * <p>A failed claim does not fail the login. The owner has to
       * be able to reach their mess, and the failure is reported
       * instead, so that the owner knows the licence was not linked.
       */
      const outcome = await claim();

      if (outcome === "linked") {
        toast.success(
          "Your AppSumo licence is linked to this mess."
        );
      } else if (outcome === "failed") {
        toast.error(
          "You are signed in, but your AppSumo licence could not " +
            "be linked. Please contact support."
        );
      } else {
        toast.success("Login successful.");
      }

      return response.data;

    } catch (error) {
      const message =
        error instanceof Error
          ? error.message
          : "Login failed.";

      setError(message);

      throw error;

    } finally {
      setLoading(false);
    }
  };

  return {
    login,
    loading,
    error,
  };
}