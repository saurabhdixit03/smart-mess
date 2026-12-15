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
       */
      const claimed = await claim();

      if (claimed) {
        toast.success(
          "Your AppSumo licence is linked to this mess."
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