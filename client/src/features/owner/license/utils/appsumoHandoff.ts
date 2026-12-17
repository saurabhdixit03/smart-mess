/**
 * The name of the URL fragment parameter that carries the AppSumo
 * handoff token.
 *
 * <p>The backend sends the browser to the signup page with the token
 * in the fragment, for example `#token=abc`. A browser never sends a
 * fragment to a server, so the token cannot leak into a request line,
 * into a referer header or into an access log.
 */
export const HANDOFF_FRAGMENT_PARAMETER = "token";

/**
 * The browser surface the handoff is read from.
 *
 * <p>The surface is injected rather than reached through the global
 * `window`, so that the extraction can be covered without a DOM. The
 * frontend test setup deliberately has no DOM and no testing library.
 */
export type HandoffLocation = {
  hash: string;
  pathname: string;
  search: string;
};

/**
 * The browser surface the handoff is removed from.
 */
export type HandoffHistory = {
  replaceState: (
    state: unknown,
    unused: string,
    url: string
  ) => void;
};

/**
 * Reads the handoff token from the URL fragment.
 *
 * <p>The token is read from the fragment only. It is never read from
 * the query string, because a query parameter travels to the server
 * and into the access logs of every proxy on the way.
 *
 * @param location the location to read.
 * @return the token, or null when the fragment carries none.
 */
export function readHandoffToken(
  location: HandoffLocation
): string | null {
  const fragment = location.hash ?? "";

  /*
   * The fragment of a URL starts with a hash sign. A URL without a
   * fragment has an empty hash, and one that was written without the
   * sign is not a fragment either.
   */
  if (!fragment.startsWith("#") || fragment.length < 2) {
    return null;
  }

  const parameters = new URLSearchParams(fragment.slice(1));

  return parameters.get(HANDOFF_FRAGMENT_PARAMETER);
}

/**
 * Removes the fragment from the address bar.
 *
 * <p>The search string and the path are preserved, so that the page
 * stays where it was. Only the fragment is dropped.
 *
 * <p>The token is removed from the address bar before it is used, so
 * that it never sits in the address bar of a screen that could be
 * shared, screenshotted or restored from the browser history.
 */
export function clearHandoffFragment(
  location: HandoffLocation,
  history: HandoffHistory
): void {
  const search = location.search ?? "";

  history.replaceState(
    {},
    "",
    location.pathname + (search ? search : "")
  );
}

/**
 * The pending handoff token of this browser.
 *
 * <p>The token is captured once, when the application starts, and it
 * is handed out once, when the claim is made.
 *
 * <h2>Why it is captured at the start</h2>
 *
 * <p>A customer who already has an account arrives on the signup page
 * and goes to the login page instead. React Router does not carry a
 * URL fragment across such a navigation, so a token that was only
 * read at the moment of the claim would be lost. The token is
 * therefore captured before any navigation can happen.
 *
 * <h2>Why it is handed out once</h2>
 *
 * <p>React StrictMode mounts every component twice in development,
 * and a customer who signs in twice would otherwise present the same
 * token twice. The backend refuses a second claim of the same token,
 * so the second attempt has to look like an absent activation rather
 * than a failure the customer is shown.
 *
 * <p>The token is never written to localStorage or to
 * sessionStorage. It lives in the memory of the page and it is gone
 * when the page is closed.
 */
let pendingToken: string | null = null;

let captured = false;

/**
 * Captures the handoff token from the address bar, once.
 *
 * <p>The fragment is removed from the address bar at once, whether or
 * not it carried a token.
 *
 * @param location the location to read.
 * @param history  the history to clean.
 */
export function captureHandoffToken(
  location: HandoffLocation,
  history: HandoffHistory
): void {
  if (captured) {
    return;
  }

  captured = true;

  pendingToken = readHandoffToken(location);

  clearHandoffFragment(location, history);
}

/**
 * Hands out the pending handoff token, once.
 *
 * @return the token, or null when there is none or it was already
 *         handed out.
 */
export function takePendingHandoffToken(): string | null {
  if (!pendingToken) {
    return null;
  }

  const token = pendingToken;

  pendingToken = null;

  return token;
}

/**
 * Forgets the pending handoff token.
 *
 * <p>It is used by the tests, so that each case starts from a known
 * state. It is not used by the application.
 */
export function forgetPendingHandoffToken(): void {
  pendingToken = null;

  captured = false;
}
