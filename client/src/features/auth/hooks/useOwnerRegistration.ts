import { useState } from "react";

import { useClaimAppSumoLicense } from "@/features/owner/license/hooks/useClaimAppSumoLicense";

import { authApi } from "../api/auth.api";
import { saveOwnerAuthSession } from "../utils/auth.utils";

import type {
  OwnerRegistrationRequest,
} from "../types/auth.types";

export function useOwnerRegistration() {
  const [loading, setLoading] = useState(false);
  const [error, setError] =
    useState<string | null>(null);

  const { claim } = useClaimAppSumoLicense();

  const register = async (
    payload: OwnerRegistrationRequest
  ) => {
    try {
      setLoading(true);
      setError(null);

      const response = await authApi.register(payload);

      saveOwnerAuthSession(response.data);

      /*
       * The customer may have arrived from AppSumo with a licence
       * that is waiting to be linked. The licence is linked to the
       * account that was just created.
       */
      await claim();

      return response.data;
    } catch (error) {
      const message =
        error instanceof Error
          ? error.message
          : "Registration failed.";

      setError(message);

      throw error;
    } finally {
      setLoading(false);
    }
  };

  return {
    register,
    loading,
    error,
  };
}