import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { claimAppSumoLicenseIfPresent } from "./useClaimAppSumoLicense";

import {
  AppSumoClaimError,
  claimAppSumoLicense,
} from "../api/licenseApi";

import {
  captureHandoffToken,
  forgetPendingHandoffToken,
} from "../utils/appsumoHandoff";

vi.mock("../api/licenseApi", async () => {
  /*
   * The error class is the real one, because the hook tells an
   * absent activation apart from a failed claim by its status.
   */
  const actual = await vi.importActual<
    typeof import("../api/licenseApi")
  >("../api/licenseApi");

  return {
    ...actual,
    claimAppSumoLicense: vi.fn(),
  };
});

const claimMock = vi.mocked(claimAppSumoLicense);

/**
 * Puts a handoff token into the address bar, the way the backend
 * does when it redirects the browser to the signup page.
 */
function arriveFromAppSumo(): void {
  captureHandoffToken(
    {
      hash: "#token=a-handoff-token",
      search: "?appsumo=activate",
      pathname: "/owner/register",
    },
    { replaceState: vi.fn() }
  );
}

beforeEach(() => {
  forgetPendingHandoffToken();
});

afterEach(() => {
  vi.restoreAllMocks();

  forgetPendingHandoffToken();
});

describe("claimAppSumoLicenseIfPresent", () => {
  it("reports a linked licence", async () => {
    arriveFromAppSumo();

    claimMock.mockResolvedValue({
      linked: true,
      status: "active",
      tierCode: "TIER_1",
      reconciled: true,
      maskedKey: "********",
    });

    await expect(claimAppSumoLicenseIfPresent()).resolves.toBe(
      "linked"
    );

    expect(claimMock).toHaveBeenCalledTimes(1);

    expect(claimMock).toHaveBeenCalledWith("a-handoff-token");
  });

  /*
   * A customer who did not arrive from AppSumo has no activation to
   * claim. The backend answers that with a 400, because there was no
   * token to identify a flow. The claim must fail quietly, because a
   * missing activation is not an error the customer has to see, and it
   * must never stop a login or a registration.
   */
  it("reports an absent activation quietly", async () => {
    arriveFromAppSumo();

    claimMock.mockRejectedValue(
      new AppSumoClaimError(
        "The AppSumo activation could not be found. Please start again.",
        400
      )
    );

    await expect(claimAppSumoLicenseIfPresent()).resolves.toBe(
      "absent"
    );
  });

  /*
   * A claim that failed for any other reason has to be reported. It
   * used to be swallowed, which left no trace at all and made the
   * failure impossible to diagnose.
   */
  it("reports a failed claim", async () => {
    arriveFromAppSumo();

    claimMock.mockRejectedValue(
      new AppSumoClaimError(
        "This AppSumo activation has already been used.",
        400
      )
    );

    await expect(claimAppSumoLicenseIfPresent()).resolves.toBe(
      "failed"
    );
  });

  it("reports a forbidden claim as a failure", async () => {
    arriveFromAppSumo();

    claimMock.mockRejectedValue(
      new AppSumoClaimError("Access denied.", 403)
    );

    await expect(claimAppSumoLicenseIfPresent()).resolves.toBe(
      "failed"
    );
  });

  /*
   * A network failure is a failure too, and it is not an absent
   * activation. It must never be mistaken for one, because the
   * licence is waiting and the customer has to hear about it.
   */
  it("reports a network failure as a failure", async () => {
    arriveFromAppSumo();

    claimMock.mockRejectedValue(new TypeError("Failed to fetch"));

    await expect(claimAppSumoLicenseIfPresent()).resolves.toBe(
      "failed"
    );
  });

  /*
   * The failure is logged, so that it leaves a trace. The message is
   * logged and nothing else, because the message never holds a
   * licence key or a token.
   */
  it("logs a failed claim", async () => {
    arriveFromAppSumo();

    const logged = vi.spyOn(console, "error").mockImplementation(
      () => undefined
    );

    claimMock.mockRejectedValue(
      new AppSumoClaimError("Access denied.", 403)
    );

    await claimAppSumoLicenseIfPresent();

    expect(logged).toHaveBeenCalledTimes(1);

    const [, message] = logged.mock.calls[0];

    expect(message).toContain("Access denied.");
  });

  /*
   * React StrictMode mounts every component twice in development, and
   * a customer who signs in twice would otherwise present the same
   * token twice. The backend refuses a second claim of the same
   * token, so the second attempt has to look like an absent
   * activation rather than a failure the customer is shown.
   */
  it("presents the token only once", async () => {
    arriveFromAppSumo();

    claimMock.mockResolvedValue({
      linked: true,
      status: "active",
      tierCode: "TIER_1",
      reconciled: true,
      maskedKey: "********",
    });

    await expect(claimAppSumoLicenseIfPresent()).resolves.toBe(
      "linked"
    );

    await expect(claimAppSumoLicenseIfPresent()).resolves.toBe(
      "absent"
    );

    expect(claimMock).toHaveBeenCalledTimes(1);
  });

  /*
   * An absent activation is not logged, because it is not a failure.
   */
  it("does not log an absent activation", async () => {
    const logged = vi.spyOn(console, "error").mockImplementation(
      () => undefined
    );

    claimMock.mockRejectedValue(
      new AppSumoClaimError(
        "The AppSumo activation could not be found. Please start again.",
        400
      )
    );

    await claimAppSumoLicenseIfPresent();

    expect(logged).not.toHaveBeenCalled();
  });

  /*
   * A customer who did not arrive from AppSumo has no token, so the
   * backend is never called. The endpoint is not a sink for a licence
   * without the token that identifies it.
   */
  it("does not call the backend without a token", async () => {
    await expect(claimAppSumoLicenseIfPresent()).resolves.toBe(
      "absent"
    );

    expect(claimMock).not.toHaveBeenCalled();
  });
});
