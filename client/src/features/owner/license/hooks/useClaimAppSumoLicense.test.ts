import { afterEach, describe, expect, it, vi } from "vitest";

import { claimAppSumoLicenseIfPresent } from "./useClaimAppSumoLicense";

import {
  AppSumoClaimError,
  claimAppSumoLicense,
} from "../api/licenseApi";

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

afterEach(() => {
  vi.restoreAllMocks();
});

describe("claimAppSumoLicenseIfPresent", () => {
  it("reports a linked licence", async () => {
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
  });

  /*
   * A customer who did not arrive from AppSumo has no activation to
   * claim. The backend answers that with a 400, because there was no
   * cookie and no token to identify a flow. The claim must fail
   * quietly, because a missing activation is not an error the
   * customer has to see, and it must never stop a login or a
   * registration.
   */
  it("reports an absent activation quietly", async () => {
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
});
