import { beforeEach, describe, expect, it, vi } from "vitest";

import {
  captureHandoffToken,
  clearHandoffFragment,
  forgetPendingHandoffToken,
  readHandoffToken,
  takePendingHandoffToken,
} from "./appsumoHandoff";

/**
 * A location that behaves like the one of a browser.
 */
function location(
  hash: string,
  search = "",
  pathname = "/owner/register"
): { hash: string; search: string; pathname: string } {
  return { hash, search, pathname };
}

/**
 * A history that records the URL it was asked to replace.
 */
function history(): {
  replaceState: ReturnType<typeof vi.fn>;
} {
  return { replaceState: vi.fn() };
}

beforeEach(() => {
  forgetPendingHandoffToken();
});

describe("readHandoffToken", () => {
  /*
   * The backend delivers the token in the fragment, for example
   * `#token=abc`. A browser never sends a fragment to a server, so
   * the token cannot leak into a request line or into an access log.
   */
  it("reads the token out of the fragment", () => {
    expect(
      readHandoffToken(location("#token=a-handoff-token"))
    ).toBe("a-handoff-token");
  });

  it("reads the token out of a fragment with other parameters", () => {
    expect(
      readHandoffToken(location("#state=staged&token=a-handoff-token"))
    ).toBe("a-handoff-token");
  });

  it("returns nothing when the fragment is empty", () => {
    expect(readHandoffToken(location(""))).toBeNull();
  });

  it("returns nothing when there is no fragment", () => {
    expect(readHandoffToken(location("#"))).toBeNull();
  });

  it("returns nothing when the fragment carries another parameter", () => {
    expect(
      readHandoffToken(location("#state=staged"))
    ).toBeNull();
  });

  /*
   * The token is never read from the query string, because a query
   * parameter travels to the server and into the access logs of
   * every proxy on the way.
   */
  it("never reads the token out of the query string", () => {
    expect(
      readHandoffToken(location("", "?token=a-handoff-token"))
    ).toBeNull();
  });
});

describe("clearHandoffFragment", () => {
  it("removes the fragment and keeps the path", () => {
    const browser = history();

    clearHandoffFragment(
      location("#token=a-handoff-token", "", "/owner/register"),
      browser
    );

    expect(browser.replaceState).toHaveBeenCalledTimes(1);

    const [, , url] = browser.replaceState.mock.calls[0];

    expect(url).toBe("/owner/register");
  });

  it("keeps the query string", () => {
    const browser = history();

    clearHandoffFragment(
      location(
        "#token=a-handoff-token",
        "?appsumo=activate",
        "/owner/register"
      ),
      browser
    );

    const [, , url] = browser.replaceState.mock.calls[0];

    expect(url).toBe("/owner/register?appsumo=activate");
  });
});

describe("captureHandoffToken", () => {
  /*
   * The token is captured once and removed from the address bar at
   * once, so that it never sits in the address bar of a screen that
   * could be shared or screenshotted.
   */
  it("captures the token and clears the fragment", () => {
    const browser = history();

    captureHandoffToken(
      location("#token=a-handoff-token", "?appsumo=activate"),
      browser
    );

    expect(
      takePendingHandoffToken()
    ).toBe("a-handoff-token");

    expect(browser.replaceState).toHaveBeenCalledTimes(1);

    const [, , url] = browser.replaceState.mock.calls[0];

    expect(url).toBe("/owner/register?appsumo=activate");
  });

  /*
   * A customer who arrived from AppSumo navigates from the signup
   * page to the login page. React Router does not carry a URL
   * fragment across such a navigation, so the token has to be
   * captured before the navigation happens.
   */
  it("keeps the token across a navigation", () => {
    captureHandoffToken(
      location("#token=a-handoff-token"),
      history()
    );

    /*
     * The navigation happened. The token is still pending.
     */
    expect(
      takePendingHandoffToken()
    ).toBe("a-handoff-token");
  });

  /*
   * The capture happens once. A second capture must not overwrite a
   * token that was already captured, because the address bar of the
   * signup page no longer carries the fragment after the first
   * capture.
   */
  it("captures only once", () => {
    captureHandoffToken(
      location("#token=a-handoff-token"),
      history()
    );

    captureHandoffToken(location(""), history());

    expect(
      takePendingHandoffToken()
    ).toBe("a-handoff-token");
  });

  /*
   * A customer who did not arrive from AppSumo has no fragment. The
   * capture still clears the address bar, so that a stale fragment
   * cannot linger.
   */
  it("captures nothing when there is no fragment", () => {
    const browser = history();

    captureHandoffToken(location(""), browser);

    expect(takePendingHandoffToken()).toBeNull();

    expect(browser.replaceState).toHaveBeenCalledTimes(1);
  });
});

describe("takePendingHandoffToken", () => {
  /*
   * The token is handed out once. React StrictMode mounts every
   * component twice, and a customer who signs in twice would
   * otherwise present the same token twice. The backend refuses a
   * second claim of the same token, so the second attempt has to look
   * like an absent activation rather than a failure.
   */
  it("hands out the token only once", () => {
    captureHandoffToken(
      location("#token=a-handoff-token"),
      history()
    );

    expect(
      takePendingHandoffToken()
    ).toBe("a-handoff-token");

    expect(takePendingHandoffToken()).toBeNull();
  });

  it("returns nothing when no token was captured", () => {
    expect(takePendingHandoffToken()).toBeNull();
  });
});
