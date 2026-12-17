import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";

import { AppSumoLicenseCard } from "./AppSumoLicenseCard";

import type {
  AppSumoLicense,
  AppSumoPendingLicense,
} from "../types/license.types";

function buildLicense(
  overrides: Partial<AppSumoLicense> = {}
): AppSumoLicense {
  return {
    linked: false,
    status: null,
    tierCode: null,
    reconciled: false,
    maskedKey: null,
    ...overrides,
  };
}

function buildPending(
  overrides: Partial<AppSumoPendingLicense> = {}
): AppSumoPendingLicense {
  return {
    stateId: 7,
    maskedKey: "********",
    status: "active",
    tier: 2,
    stagedAt: "2026-12-14T10:00:00",
    expiresAt: "2026-12-14T10:15:00",
    ...overrides,
  };
}

function render(
  overrides: Partial<
    React.ComponentProps<typeof AppSumoLicenseCard>
  > = {}
): string {
  return renderToStaticMarkup(
    <AppSumoLicenseCard
      license={buildLicense()}
      pending={[]}
      loading={false}
      error={null}
      outcome={null}
      starting={false}
      resuming={false}
      confirming={false}
      onStart={() => {}}
      onResume={() => {}}
      onConfirm={() => {}}
      {...overrides}
    />
  );
}

describe("AppSumoLicenseCard", () => {
  it("shows that no licence is linked", () => {
    const markup = render();

    expect(markup).toContain("No licence is linked");
    expect(markup).toContain("Connect AppSumo Licence");
    expect(markup).not.toContain("Link Licence");
  });

  it("shows the status, the tier and the masked key of a linked licence", () => {
    const markup = render({
      license: buildLicense({
        linked: true,
        status: "ACTIVE",
        tierCode: "TIER_2",
        maskedKey: "********",
      }),
    });

    expect(markup).toContain("Active");
    expect(markup).toContain("Tier: TIER_2");
    expect(markup).toContain("Key: ********");
    expect(markup).not.toContain("Connect AppSumo Licence");
  });

  it("shows a deactivated licence as deactivated", () => {
    const markup = render({
      license: buildLicense({
        linked: true,
        status: "DEACTIVATED",
        tierCode: "TIER_2",
      }),
    });

    expect(markup).toContain("Deactivated");
    expect(markup).not.toContain("Active");
  });

  it("shows a staged licence that can be confirmed", () => {
    const markup = render({
      pending: [buildPending()],
    });

    expect(markup).toContain("Licence ready to link");
    expect(markup).toContain("Link Licence");
    expect(markup).toContain("Tier 2");
  });

  it("shows the outcome of a callback that staged a licence", () => {
    const markup = render({
      outcome: "staged",
    });

    expect(markup).toContain(
      "The licence was retrieved from AppSumo."
    );
    expect(markup).toContain('role="status"');
  });

  it("shows the outcome of a cancelled callback", () => {
    const markup = render({
      outcome: "cancelled",
    });

    expect(markup).toContain(
      "The AppSumo authorisation was cancelled."
    );
  });

  it("shows the error of a failed request", () => {
    const markup = render({
      error: "Unable to load the AppSumo licence.",
    });

    expect(markup).toContain("Unable to load the AppSumo licence.");
    expect(markup).toContain('role="alert"');
  });

  it("shows the loading state", () => {
    const markup = render({ loading: true });

    expect(markup).toContain("Loading licence...");
    expect(markup).not.toContain("Connect AppSumo Licence");
  });

  it("never shows the complete license key", () => {
    const markup = render({
      license: buildLicense({
        linked: true,
        status: "ACTIVE",
        maskedKey: "3fdc52a6-8e6f-4a44-9f36-2c9f3d0b6c11",
      }),
    });

    expect(markup).not.toContain(
      "3fdc52a6-8e6f-4a44-9f36-2c9f3d0b6c11"
    );
  });
});
