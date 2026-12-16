import { beforeEach, describe, expect, it, vi } from "vitest";

const fetchMock = vi.fn();

vi.stubGlobal("fetch", fetchMock);

vi.mock("@/features/auth/utils/auth.utils", () => ({
  getAccessToken: () => "a-token",
}));

import {
  AppSumoClaimError,
  claimAppSumoLicense,
  confirmAppSumoLicense,
  getAppSumoLicense,
  getPendingAppSumoLicenses,
  startAppSumoLink,
} from "./licenseApi";

/*
 * The base URL of the API, as it is configured.
 *
 * <p>It already ends in "/api", so an endpoint must not repeat that
 * segment.
 */
const API_BASE_URL = "http://localhost:8080/api";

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

  /*
   * The base URL already ends in "/api". An endpoint that repeats
   * that segment produces a path that no controller maps, and the
   * request is refused by the security chain before it reaches the
   * endpoint.
   *
   * <p>The assertions are exact, because a substring assertion
   * passes for a duplicated path as well.
   */
  it("builds the start URL without a duplicated api segment", async () => {
    fetchMock.mockResolvedValue({
      ok: true,
      status: 204,
    } as Response);

    await startAppSumoLink();

    const [url] = fetchMock.mock.calls[0];

    expect(url).toBe(
      `${API_BASE_URL}/appsumo/license/link/start`
    );
    expect(url).not.toContain("/api/api/");
  });

  it("builds the licence URL without a duplicated api segment", async () => {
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

    const [url] = fetchMock.mock.calls[0];

    expect(url).toBe(`${API_BASE_URL}/appsumo/license`);
    expect(url).not.toContain("/api/api/");
  });

  it("builds the pending URL without a duplicated api segment", async () => {
    fetchMock.mockResolvedValue(jsonResponse([]));

    await getPendingAppSumoLicenses();

    const [url] = fetchMock.mock.calls[0];

    expect(url).toBe(
      `${API_BASE_URL}/appsumo/license/link/pending`
    );
    expect(url).not.toContain("/api/api/");
  });

  it("builds the confirmation URL without a duplicated api segment", async () => {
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

    const [url] = fetchMock.mock.calls[0];

    expect(url).toBe(
      `${API_BASE_URL}/appsumo/license/link/confirm`
    );
    expect(url).not.toContain("/api/api/");
  });

  it("builds the claim URL without a duplicated api segment", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({
        linked: true,
        status: "ACTIVE",
        tierCode: "TIER_2",
        reconciled: false,
        maskedKey: "********",
      })
    );

    await claimAppSumoLicense();

    const [url] = fetchMock.mock.calls[0];

    expect(url).toBe(
      `${API_BASE_URL}/appsumo/license/link/claim`
    );
    expect(url).not.toContain("/api/api/");
  });

  /*
   * The claim carries the handoff token in an HttpOnly cookie that
   * the backend set, so the request has to be sent with credentials.
   */
  it("sends the claim request with credentials", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({
        linked: true,
        status: "ACTIVE",
        tierCode: "TIER_2",
        reconciled: false,
        maskedKey: "********",
      })
    );

    await claimAppSumoLicense();

    const [, options] = fetchMock.mock.calls[0];

    expect(options.credentials).toBe("include");
  });

  /*
   * The failure of a claim has to carry the status, because the
   * status tells an absent activation apart from a claim that was
   * refused for another reason. The two have to be told apart, or a
   * real failure is swallowed.
   */
  it("reports the status of a failed claim", async () => {
    fetchMock.mockResolvedValue({
      ok: false,
      status: 400,
      json: async () => ({
        timestamp: "2026-12-16T10:00:00",
        success: false,
        message:
          "The AppSumo activation could not be found. Please start again.",
        path: "/api/appsumo/license/link/claim",
        data: null,
      }),
    } as Response);

    await expect(claimAppSumoLicense()).rejects.toThrow(
      AppSumoClaimError
    );

    try {
      await claimAppSumoLicense();

      expect.unreachable();

    } catch (error) {
      expect(error).toBeInstanceOf(AppSumoClaimError);
      expect((error as AppSumoClaimError).status).toBe(400);
    }
  });

  /*
   * A response that is not JSON still has a status, and the status
   * is what tells the failure apart.
   */
  it("reports the status of a claim that answered with no JSON", async () => {
    fetchMock.mockResolvedValue({
      ok: false,
      status: 502,
      json: async () => {
        throw new SyntaxError("Unexpected token");
      },
    } as unknown as Response);

    try {
      await claimAppSumoLicense();

      expect.unreachable();

    } catch (error) {
      expect(error).toBeInstanceOf(AppSumoClaimError);
      expect((error as AppSumoClaimError).status).toBe(502);
    }
  });
});
