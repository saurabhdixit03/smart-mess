import { useState } from "react";
import type { FormEvent } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";

import { useOwnerLogin } from "../hooks/useOwnerLogin";

import {
  Button,
  Card,
  Input,
  Label,
} from "@/components/common/ui";

export default function OwnerLoginPage() {
  const navigate = useNavigate();

  const [searchParams] = useSearchParams();

  const {
    login,
    loading,
    error,
  } = useOwnerLogin();

  /*
   * The customer arrived from AppSumo with a licence that is waiting
   * to be linked. The licence is linked to the account they sign in
   * to.
   */
  const fromAppSumo =
    searchParams.get("appsumo") === "activate";

  /*
   * The marker is carried over, so that the signup page knows the
   * customer arrived from AppSumo.
   */
  const registerPath = fromAppSumo
    ? "/owner/register?appsumo=activate"
    : "/owner/register";

  const [email, setEmail] = useState("");

  const [password, setPassword] =
    useState("");

  const accountNotFound =
    error?.toLowerCase().includes("owner not found") ||
    error?.toLowerCase().includes("account not found");

  const handleSubmit = async (
    event: FormEvent
  ) => {
    event.preventDefault();

    try {
      await login({
        email,
        password,
      });

      navigate("/owner");

    } catch {
      // Error is already handled by the hook.
    }
  };

  return (
    <div className="flex min-h-full items-center justify-center px-4 py-8">

      <Card className="w-full max-w-md">

        <Card.Header>
          <h1 className="text-xl font-semibold text-[var(--color-text)]">
            Owner Login
          </h1>

          <p className="mt-1 text-sm text-[var(--color-text-secondary)]">
            Sign in to manage your mess
          </p>
        </Card.Header>

        <Card.Body>
          <form
            onSubmit={handleSubmit}
            className="space-y-5"
          >

            {fromAppSumo && (
              <p
                role="status"
                className="rounded-lg border border-[var(--color-border)] bg-[var(--color-surface)] p-3 text-sm text-[var(--color-text-secondary)]"
              >
                Your AppSumo licence is linked to the account you
                sign in to.
              </p>
            )}

            <div>
              <Label
              htmlFor="email"
              required
            >
              Email
              </Label>

            <Input
              id="email"
              type="email"
              value={email}
              onChange={(event) =>
              setEmail(event.target.value)
            }
              placeholder="Enter email address"
              autoComplete="email"
              fullWidth
              required
            />
          </div>

            <div>
              <Label
                htmlFor="password"
                required
              >
                Password
              </Label>

              <Input
                id="password"
                type="password"
                value={password}
                onChange={(event) =>
                  setPassword(event.target.value)
                }
                placeholder="Enter password"
                autoComplete="current-password"
                fullWidth
                required
              />
            </div>

            <div className="text-right">
              <button
                type="button"
                onClick={() =>
                  navigate("/forgot-password?role=OWNER")
                }
                className="text-sm font-medium text-[var(--color-primary)] hover:underline"
                >
                  Forgot Password?
              </button>
            </div>

            {error && (
              <div className="space-y-2">

                <p className="text-sm text-red-500">
                  {accountNotFound
                    ? "No owner account found with this email address."
                    : error}
                </p>

                {accountNotFound && (
                  <Button
                    type="button"
                    variant="outline"
                    fullWidth
                    onClick={() =>
                      navigate(registerPath)
                    }
                  >
                    Register First
                  </Button>
                )}

              </div>
            )}

            <Button
              type="submit"
              size="lg"
              fullWidth
              disabled={loading}
            >
              {loading
                ? "Logging in..."
                : "Login"}
            </Button>

          </form>
        </Card.Body>

        <Card.Footer>
          <p className="text-center text-sm text-[var(--color-text-secondary)]">
            Don't have an account?{" "}

            <button
              type="button"
              onClick={() =>
                navigate(registerPath)
              }
              className="font-semibold text-[var(--color-primary)] hover:underline"
            >
              Register
            </button>
          </p>
        </Card.Footer>

      </Card>

    </div>
  );
}