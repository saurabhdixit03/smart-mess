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
  resumeAppSumoLicense,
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

    await claimAppSumoLicense("a-handoff-token");

    const [url] = fetchMock.mock.calls[0];

    expect(url).toBe(
      `${API_BASE_URL}/appsumo/license/link/claim`
    );
    expect(url).not.toContain("/api/api/");
  });

  /*
   * The handoff token travels in the body of the request.
   *
   * <p>It used to travel in a SameSite=None cookie. The claim is a
   * cross site request, and a browser that blocks third party cookies
   * did not deliver that cookie, so the claim was refused before it
   * ever reached the backend.
   */
  it("sends the handoff token in the body of the claim", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({
        linked: true,
        status: "ACTIVE",
        tierCode: "TIER_2",
        reconciled: false,
        maskedKey: "********",
      })
    );

    await claimAppSumoLicense("a-handoff-token");

    const [, options] = fetchMock.mock.calls[0];

    expect(options.body).toBe(
      JSON.stringify({ handoffToken: "a-handoff-token" })
    );
  });

  /*
   * The claim no longer depends on a cookie being delivered across
   * origins, so it must not ask for credentials.
   */
  it("does not send credentials on the claim request", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({
        linked: true,
        status: "ACTIVE",
        tierCode: "TIER_2",
        reconciled: false,
        maskedKey: "********",
      })
    );

    await claimAppSumoLicense("a-handoff-token");

    const [, options] = fetchMock.mock.calls[0];

    expect(options.credentials).toBeUndefined();
  });

  it("sends the bearer token on the claim request", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({
        linked: true,
        status: "ACTIVE",
        tierCode: "TIER_2",
        reconciled: false,
        maskedKey: "********",
      })
    );

    await claimAppSumoLicense("a-handoff-token");

    const [, options] = fetchMock.mock.calls[0];

    expect(options.headers.Authorization).toBe("Bearer a-token");
  });

  /*
   * The resumption carries a fresh AppSumo authorization code, so
   * that the backend can prove that the caller owns the staged
   * licence. The identifier of the flow is optional, because a
   * customer has no way of learning it.
   */
  it("sends the code on the resumption", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({
        handoffToken: "a-fresh-token",
        stateId: 7,
        expiresAt: "2026-12-16T10:15:00",
      })
    );

    const resumed = await resumeAppSumoLicense("a-code");

    const [url, options] = fetchMock.mock.calls[0];

    expect(url).toBe(
      `${API_BASE_URL}/appsumo/license/link/resume`
    );
    expect(options.body).toBe(
      JSON.stringify({ code: "a-code" })
    );
    expect(resumed.handoffToken).toBe("a-fresh-token");
  });

  /*
   * The identifier of the flow is sent when the caller knows it, so
   * that a request that names another flow is refused.
   */
  it("sends the state on the resumption when it is known", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({
        handoffToken: "a-fresh-token",
        stateId: 7,
        expiresAt: "2026-12-16T10:15:00",
      })
    );

    await resumeAppSumoLicense("a-code", 7);

    const [, options] = fetchMock.mock.calls[0];

    expect(options.body).toBe(
      JSON.stringify({ stateId: 7, code: "a-code" })
    );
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

    await expect(claimAppSumoLicense("a-handoff-token")).rejects.toThrow(
      AppSumoClaimError
    );

    try {
      await claimAppSumoLicense("a-handoff-token");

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
      await claimAppSumoLicense("a-handoff-token");

      expect.unreachable();

    } catch (error) {
      expect(error).toBeInstanceOf(AppSumoClaimError);
      expect((error as AppSumoClaimError).status).toBe(502);
    }
  });
});
