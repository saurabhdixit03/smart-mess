import { beforeEach, describe, expect, it, vi } from "vitest";

const fetchMock = vi.fn();

vi.stubGlobal("fetch", fetchMock);

vi.mock("@/features/auth/utils/auth.utils", () => ({
  getAccessToken: () => "a-token",
}));

import {
  confirmAppSumoLicense,
  getAppSumoLicense,
  getPendingAppSumoLicenses,
  startAppSumoLink,
} from "./licenseApi";

function jsonResponse(data: unknown): Response {
  return {
    ok: true,
    json: async () => ({
      timestamp: "2026-12-14T10:00:00",
      success: true,
      message: "ok",
      path: "/api/appsumo",
      data,
    }),
  } as Response;
}

describe("licenseApi", () => {
  beforeEach(() => {
    fetchMock.mockReset();
  });

  it("sends the start request with credentials", async () => {
    fetchMock.mockResolvedValue({
      ok: true,
      status: 204,
    } as Response);

    await startAppSumoLink();

    const [, options] = fetchMock.mock.calls[0];

    /*
     * The backend sets the correlation ticket as an HttpOnly cookie,
     * so the request has to be sent with credentials. It is the only
     * request in the application that needs them.
     */
    expect(options.credentials).toBe("include");
  });

  it("sends the bearer token on the start request", async () => {
    fetchMock.mockResolvedValue({
      ok: true,
      status: 204,
    } as Response);

    await startAppSumoLink();

    const [url, options] = fetchMock.mock.calls[0];

    expect(url).toContain("/api/appsumo/license/link/start");
    expect(options.headers.Authorization).toBe("Bearer a-token");
  });

  it("does not send credentials on the read requests", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({
        linked: false,
        status: null,
        tierCode: null,
        reconciled: false,
        maskedKey: null,
      })
    );

    await getAppSumoLicense();

    const [, options] = fetchMock.mock.calls[0];

    expect(options.credentials).toBeUndefined();
  });

  it("does not send credentials on the confirmation request", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({
        linked: true,
        status: "ACTIVE",
        tierCode: "TIER_2",
        reconciled: false,
        maskedKey: "********",
      })
    );

    await confirmAppSumoLicense(7);

    const [url, options] = fetchMock.mock.calls[0];

    expect(url).toContain("/api/appsumo/license/link/confirm");
    expect(options.credentials).toBeUndefined();
    expect(options.body).toBe(JSON.stringify({ stateId: 7 }));
  });

  it("reads the pending licences", async () => {
    fetchMock.mockResolvedValue(jsonResponse([]));

    const pending = await getPendingAppSumoLicenses();

    const [url] = fetchMock.mock.calls[0];

    expect(url).toContain("/api/appsumo/license/link/pending");
    expect(pending).toEqual([]);
  });

  it("throws the message of a failed request", async () => {
    fetchMock.mockResolvedValue({
      ok: false,
      json: async () => ({
        timestamp: "2026-12-14T10:00:00",
        success: false,
        message: "This AppSumo licence is already linked to another mess.",
        path: "/api/appsumo",
        data: null,
      }),
    } as Response);

    await expect(getAppSumoLicense()).rejects.toThrow(
      "This AppSumo licence is already linked to another mess."
    );
  });
});
