import { useState } from "react";
import type { FormEvent } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import { toast } from "sonner";

import { useOwnerRegistration } from "../hooks/useOwnerRegistration";

import {
  Button,
  Card,
  Input,
  Label,
} from "@/components/common/ui";

export default function OwnerRegistrationPage() {
  const navigate = useNavigate();

  const [searchParams] = useSearchParams();

  const {
    register,
    loading,
    error,
  } = useOwnerRegistration();

  /*
   * The customer arrived from AppSumo with a licence that is waiting
   * to be linked. The licence is linked to the account they create
   * here.
   */
  const fromAppSumo =
    searchParams.get("appsumo") === "activate";

  /*
   * The marker is carried over, so that the login page knows the
   * customer arrived from AppSumo.
   *
   * <p>The handoff token itself is not carried over. It lives in the
   * memory of the page, and React Router does not carry a URL
   * fragment across a navigation.
   */
  const loginPath = fromAppSumo
    ? "/owner/login?appsumo=activate"
    : "/owner/login";

  const [fullName, setFullName] = useState("");
  const [messName, setMessName] = useState("");
  const [mobileNumber, setMobileNumber] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();

    try {
      await register({
        fullName,
        messName,
        mobileNumber,
        email,
        password,
      });

      toast.success(
        "Registration successful."
      );

      navigate("/owner");

    } catch {
      // Error is already handled by the hook.
    }
  };

  return (
    <div className="flex min-h-full items-center justify-center px-4 py-8">

      <Card className="w-full max-w-lg">

        <Card.Header>
          <h1 className="text-xl font-semibold text-[var(--color-text)]">
            Owner Registration
          </h1>

          <p className="mt-1 text-sm text-[var(--color-text-secondary)]">
            Create your Smart Mess owner account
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
                create here.
              </p>
            )}

            <div>
              <Label htmlFor="fullName" required>
                Full Name
              </Label>

              <Input
                id="fullName"
                type="text"
                value={fullName}
                onChange={(event) =>
                  setFullName(event.target.value)
                }
                placeholder="Enter your full name"
                autoComplete="name"
                fullWidth
                required
              />
            </div>

            <div>
              <Label htmlFor="messName" required>
                Mess Name
              </Label>

              <Input
                id="messName"
                type="text"
                value={messName}
                onChange={(event) =>
                  setMessName(event.target.value)
                }
                placeholder="Enter your mess name"
                autoComplete="organization"
                fullWidth
                required
              />
            </div>

            <div>
              <Label htmlFor="mobileNumber" required>
                Mobile Number
              </Label>

              <Input
                id="mobileNumber"
                type="tel"
                value={mobileNumber}
                onChange={(event) =>
                  setMobileNumber(event.target.value)
                }
                placeholder="Enter mobile number"
                autoComplete="tel"
                fullWidth
                required
              />
            </div>

            <div>
              <Label htmlFor="email" required>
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
              <Label htmlFor="password" required>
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
                autoComplete="new-password"
                fullWidth
                required
              />
            </div>

            {error && (
              <p className="text-sm text-red-500">
                {error}
              </p>
            )}

            <Button
              type="submit"
              size="lg"
              fullWidth
              disabled={loading}
            >
              {loading
                ? "Creating account..."
                : "Create Account"}
            </Button>

          </form>
        </Card.Body>

        <Card.Footer>
          <p className="text-center text-sm text-[var(--color-text-secondary)]">
            Already have an account?{" "}

            <button
              type="button"
              onClick={() =>
                navigate(loginPath)
              }
              className="font-semibold text-[var(--color-primary)] hover:underline"
            >
              Login
            </button>
          </p>
        </Card.Footer>

      </Card>

    </div>
  );
}