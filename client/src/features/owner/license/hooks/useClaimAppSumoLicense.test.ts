import { describe, expect, it, vi } from "vitest";

import { claimAppSumoLicenseIfPresent } from "./useClaimAppSumoLicense";

import { claimAppSumoLicense } from "../api/licenseApi";

vi.mock("../api/licenseApi", () => ({
  claimAppSumoLicense: vi.fn(),
}));

const claimMock = vi.mocked(claimAppSumoLicense);

describe("claimAppSumoLicenseIfPresent", () => {
  it("reports a successful claim", async () => {
    claimMock.mockResolvedValue({
      linked: true,
      status: "active",
      tierCode: "TIER_1",
      reconciled: true,
      maskedKey: "********",
    });

    await expect(claimAppSumoLicenseIfPresent()).resolves.toBe(true);

    expect(claimMock).toHaveBeenCalledTimes(1);
  });

  /*
   * A customer who did not arrive from AppSumo has no activation to
   * claim. The claim must fail quietly, because a missing activation
   * is not an error the customer has to see, and it must never stop
   * a login or a registration.
   */
  it("reports a failed claim without throwing", async () => {
    claimMock.mockRejectedValue(
      new Error(
        "The AppSumo activation could not be found. Please start again."
      )
    );

    await expect(claimAppSumoLicenseIfPresent()).resolves.toBe(false);
  });
});
