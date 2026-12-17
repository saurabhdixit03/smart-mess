import { useState } from "react";

import { useClaimAppSumoLicense } from "@/features/owner/license/hooks/useClaimAppSumoLicense";

import { authApi } from "../api/auth.api";
import { saveOwnerAuthSession } from "../utils/auth.utils";

import type {
  OwnerRegistrationRequest,
} from "../types/auth.types";

import { toast } from "sonner";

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
       *
       * <p>The handoff token is taken from the address bar and sent
       * in the body of the claim. It is taken once, so a repeated
       * registration does not present the same token twice.
       *
       * <p>A failed claim does not fail the registration. The account
       * exists, and the owner has to be able to reach it. The
       * failure is reported instead, so that the owner knows the
       * licence was not linked.
       */
      const outcome = await claim();

      if (outcome === "failed") {
        toast.error(
          "Your account was created, but your AppSumo licence " +
            "could not be linked. Please contact support."
        );
      } else if (outcome === "linked") {
        toast.success(
          "Your AppSumo licence is linked to your mess."
        );
      }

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