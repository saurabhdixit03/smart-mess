# AppSumo Licensing — Release Guide

The deployment guide for the AppSumo licensing integration. It lists
what has to be in place before the integration is switched on, in
which order the steps are performed, and how the result is verified.

The design is in [AppSumo Licensing](APPSUMO_LICENSING.md). This
document is about the release, not about the design.

## Contents

- [Before you start](#before-you-start)
- [The environment variables](#the-environment-variables)
- [The Partner Portal configuration](#the-partner-portal-configuration)
- [The deployment order](#the-deployment-order)
- [The end to end verification](#the-end-to-end-verification)
- [The rollback](#the-rollback)
- [What to check when something goes wrong](#what-to-check-when-something-goes-wrong)

## Before you start

The integration is off by default. `APPSUMO_ENABLED` is `false`
until it is set to `true`, so nothing changes for an existing
deployment until the switch is thrown.

Three things have to be true before the switch is thrown:

1. The database is migrated to V4.
2. The Partner Portal holds the exact OAuth Redirect URL that the
   backend is configured with.
3. The encryption key and the lookup hash key are set, and they are
   **stable**.

The third point is the one that is easy to get wrong. The encryption
key encrypts the licence keys at rest, and the lookup hash key
computes the hash that a licence is found by. **A licence that was
linked with one encryption key cannot be read with another.** A
licence key that was encrypted with a key that is no longer
configured cannot be decrypted, so the licence is lost even though
the database still holds its ciphertext.

Both keys are therefore treated as permanent. Rotating them is a
data migration, not a configuration change, and there is no
migration for it yet.

The two keys are independent of each other. The lookup hash key can
never be used to derive the encryption key, and rotating one of them
does not affect the other.

## The environment variables

### The backend

Every variable below is read by the backend. The ones marked
**required** have to be set before `APPSUMO_ENABLED` is turned on.

| Variable | Required | Purpose |
| --- | --- | --- |
| `APPSUMO_ENABLED` | yes | Turns the integration on. `false` until the release. |
| `APPSUMO_PRIVATE_KEY` | yes | The webhook private key. It is **also** the API key of the Licensing API, so one value serves both. |
| `APPSUMO_ENCRYPTION_KEY` | yes | 32 bytes, base64. Encrypts the licence keys at rest. Permanent. |
| `APPSUMO_LOOKUP_HASH_KEY` | yes | At least 32 bytes, base64. Computes the lookup hash. Permanent. |
| `APPSUMO_CLIENT_ID` | yes | The OAuth client id from the Partner Portal. |
| `APPSUMO_CLIENT_SECRET` | yes | The OAuth client secret from the Partner Portal. |
| `APPSUMO_REDIRECT_URI` | yes | The registered OAuth Redirect URL. It has to match the Portal **exactly**. |
| `FRONTEND_URL` | yes | The address of the Smart Mess frontend. The OAuth callback redirects the browser back to it. |
| `CORS_ALLOWED_ORIGINS` | yes | The origins that may reach the API with a browser, comma separated. The credentialed CORS response is scoped to the AppSumo paths, but the origins themselves are shared by every path. It has to name every frontend origin that talks to this API, or the browser refuses the credentialed link start request. |
| `APPSUMO_SECURE_COOKIES` | in production | `true` in production. It is already set in `application-prod.properties`. |
| `APPSUMO_ACTIVATION_ENTRY_URL` | no | The AppSumo activation page. The **frontend** owns the redirect to it, so the backend does not read this value. It is kept for the deployments that already set it. |

The values that have a safe default and do not have to be set:

| Property | Default | Purpose |
| --- | --- | --- |
| `app.appsumo.oauth-state-expiration-minutes` | `15` | How long a pending linking flow stays valid. |
| `app.appsumo.connect-timeout-millis` | `5000` | The connect timeout of an AppSumo call. |
| `app.appsumo.read-timeout-millis` | `10000` | The read timeout of an AppSumo call. |
| `app.appsumo.reconciliation-sweep-minutes` | `5` | How often the sweep retries a reconciliation that a crash skipped. |
| `app.appsumo.staging-sweep-minutes` | `60` | How often the staged licence of an expired flow is cleared. |

The endpoints themselves are constants of the AppSumo contract. They
are configurable only so that a test can point the client at a stub,
and they are never meant to be changed in a deployment.

### The frontend

| Variable | Required | Purpose |
| --- | --- | --- |
| `VITE_APPSUMO_ACTIVATION_URL` | no | The AppSumo page a customer activates a licence from. The owner is sent there, because AppSumo initiates the redirect. It is only used by the internal linking flow, the one an owner starts from the settings page. A customer who activates a licence on AppSumo reaches the callback directly and never uses this value. |
| `VITE_API_BASE_URL` | yes | The address of the backend. |
| `VITE_WS_URL` | yes | The address of the WebSocket. |

`VITE_APPSUMO_ACTIVATION_URL` is a build time variable. A change to
it needs a **rebuild** of the frontend, not a restart of it.

### The tier limits

Every tier is unlimited by default. The mechanism is enforced, but
the pricing intent has not been decided, so setting a limit is an
explicit act.

| Property | Meaning |
| --- | --- |
| `app.licensing.none.*` | The limits of a mess without a licence. |
| `app.licensing.tier1.*` | The limits of the first paid tier. |
| `app.licensing.tier2.*` | The limits of the second paid tier. |
| `app.licensing.tier3.*` | The limits of the third paid tier. |

Each tier has four properties:

```properties
app.licensing.tier1.max-customers=-1
app.licensing.tier1.max-history-months=-1
app.licensing.tier1.menu-intelligence-enabled=true
app.licensing.tier1.advanced-insights-enabled=true
```

- `max-customers` — the number of customers a mess may register. A
  negative number means no limit. The limit is checked in the same
  transaction as the registration, so two concurrent registrations
  cannot both pass the check.
- `max-history-months` — the number of months of history the AI
  analysis may look back over. A negative number means no limit. The
  tier is the narrower of the tier and the application, so a tier can
  only shorten the window, never extend it.
- `menu-intelligence-enabled` — whether the AI menu intelligence may
  be used at all. The check is in the trigger service, so the
  scheduler obeys it as well as the owner.
- `advanced-insights-enabled` — whether the advanced insights may be
  used. The check is in the insights service, so every caller obeys
  it.

The tier of a licence is the integer that AppSumo reports, so a
licence of tier 2 uses the limits of `app.licensing.tier2.*`. A tier
that the application does not know, such as a tier 4 that AppSumo
adds later, falls back to the limits of `none`, so a new tier never
silently gains access.

**Setting a limit for the first time is a decision with a visible
effect.** A mess that is already over a new customer limit keeps its
existing customers, but it cannot register another one until it is
over the limit. The limits should therefore be set at the same time
as the tiers are announced, and not before.

## The Partner Portal configuration

Three things are registered in the AppSumo Partner Portal.

1. **The product**, with its tiers. The tier numbers are what the
   implementation reads, so the order of the tiers in the Portal is
   the order of `app.licensing.tier1.*`, `tier2.*` and `tier3.*`.
2. **The API key**, which is also the webhook private key. It is the
   value of `APPSUMO_PRIVATE_KEY`.
3. **The OAuth Redirect URL.** It has to match `APPSUMO_REDIRECT_URI`
   exactly, including the scheme, the host and the path. A mismatch
   is refused by AppSumo with a `403`, and it fails during the
   callback, not during the start.

   AppSumo validates the Redirect URL by sending a plain GET to it
   with no payload, and it requires a `200` that does not redirect.
   The callback endpoint answers that probe with a `200` and changes
   nothing. A request that carries an authorization code is a real
   callback and keeps its existing behaviour.

The activation entry URL is the page a customer activates a licence
from. The frontend sends the owner there, so it has to be set in the
frontend environment and not only in the Portal.

## The deployment order

The order matters, because the first two steps change the schema and
the last one changes the behaviour.

### Step one, migrate the database

The Flyway migration V4 adds the OAuth flow table and the columns of
the OAuth state. It adds tables and columns only. It does not
change an existing one, and it does not rewrite data.

```bash
mvn flyway:migrate
```

The backend runs Flyway itself on startup, so a normal deployment
does this step on its own. Run it by hand only when the migration
has to be verified before the new backend is started.

The migration is additive, so the old backend keeps working against
the migrated schema. That is what makes the rollback in the next
section possible.

### Step two, deploy the backend with the integration off

Set every environment variable of the previous section, but leave
`APPSUMO_ENABLED=false`.

The backend starts, the migration runs, and the licensing components
load. **A missing or malformed encryption key or lookup hash key
stops the startup.** That is deliberate: a missing key must never be
discovered at the first licence, because the licence would be
encrypted with a placeholder or lost.

Check that the backend came up and that the licensing endpoints
answer.

```bash
curl -s -o /dev/null -w '%{http_code}\n' \
  https://api.smartmess.app/api/appsumo/license/link/pending
```

A `401` is the expected answer. It proves that the endpoint is
deployed and that it is protected by the JWT.

### Step three, deploy the frontend

Set `VITE_APPSUMO_ACTIVATION_URL` and rebuild.

The frontend reads the activation page only when the owner starts a
linking, so a frontend that is deployed without the variable still
works, and only the "connect a licence" button reports that the
activation page is not configured.

### Step four, register the Redirect URL

If the Redirect URL has not been registered yet, this is the moment.
It has to be the exact value of `APPSUMO_REDIRECT_URI`.

### Step five, turn the integration on

Set `APPSUMO_ENABLED=true` and restart the backend.

The effect of this step:

- The webhook endpoint starts verifying the signature of the
  AppSumo events and records them.
- The licensing endpoints start answering.
- The entitlements start being read.

**The entitlements are read from the licence of a mess.** A mess
that has no licence gets the limits of `app.licensing.none.*`,
which are the limits the application applied before the integration
existed. A mess that has a licence gets the limits of its tier.

### Step six, verify

The next section.

## The end to end verification

The verification uses one owner, one mess and one licence that was
bought for the product.

### One, the webhook is accepted

Buy a licence, or ask AppSumo to send a test event. The licence key
is in the event payload.

```bash
curl -s -X POST https://api.smartmess.app/api/webhooks/appsumo \
  -H 'Content-Type: application/json' \
  -H 'X-AppSumo-Signature: <the signature from the event>' \
  --data '<the exact payload>'
```

A `200` means the signature was accepted. A `401` means it was not,
and the signature header name or the signing algorithm is wrong.

Check that the key is recorded as unmatched. It is expected to be
unmatched at this point, because no owner has linked it yet.

### Two, the owner links the licence

1. Sign in as the owner.
2. Open the settings page.
3. Press "Connect an AppSumo licence".
4. The browser goes to the AppSumo activation page.
5. Approve the licence.
6. The browser comes back to the settings page and reports that the
   licence was retrieved.
7. The licence is shown as waiting to be linked.
8. Press the confirm button.

After the confirmation the licence is shown with its tier.

The staging between the callback and the confirmation is deliberate.
The callback may only stage the licence, because it is reached by a
browser redirect that carries no owner token. The confirmation is the
step that links, and it requires the owner token.

### Three, the licence reached the mess

The owner status card in the settings page shows the licence and its
tier. The mess now has one licence row and one encrypted key row.

### Four, the entitlement is enforced

This only applies once a limit has been configured. With the default
configuration every tier is unlimited, so there is nothing to see.

Set a limit of `0` customers for the tier of the mess, restart, and
try to register a customer. The registration is refused with a `400`
that names the limit. Then set the limit back.

### Five, a refund suspends the owner

Refund the licence in the Partner Portal. AppSumo sends a
`deactivate` event.

Within the reconciliation sweep interval, which is five minutes by
default, all of the following must be true:

- The licence is deactivated.
- The owner is suspended.
- The owner can no longer log in.
- The owner can no longer use an existing token. The token is still
  cryptographically valid, but every authentication path resolves the
  account from the database, so the suspension reaches it
  immediately.
- The owner can no longer open a WebSocket.
- The customers of the mess and their records are untouched.

### Six, a reversed refund restores the owner

If the refund is reversed, AppSumo sends an `activate` event, and
the licence and the owner are restored.

An owner that was suspended administratively, rather than by a
licence, is **not** restored by a reactivation. The two suspensions
are kept apart on purpose.

## The rollback

The rollback is possible, because V4 is additive and the old backend
runs against the migrated schema.

1. Set `APPSUMO_ENABLED=false` and restart the backend.
2. The licensing endpoints stop answering, the webhook stops
   recording, and the entitlements stop being read.

Two things have to be understood before a rollback is used.

- **The licences that were linked stay linked.** The rows are
  there, and they are still encrypted with the configured key. A
  later re-enable picks them up.
- **A rollback does not restore a suspended owner.** The
  suspension is a row in the database, and it is not touched by the
  switch. An owner that was suspended by a refund stays suspended
  until the licence is reactivated or until a person changes the
  status.

Rolling back is therefore only safe while no licence has been
refunded. If a licence has been refunded and the owner should have
access again, the status has to be changed in the database, and that
is a decision for a person.

### The origins of the browser

`CORS_ALLOWED_ORIGINS` is the list of the origins that may reach the
API with a browser. It has to name every frontend origin that talks
to this API, or the browser refuses the credentialed link start
request, and the linking fails with a message about the network
rather than about the origin.

The credentialed response is scoped to the AppSumo paths, so only the
link start request and the pending list carry the credentialed
headers. Every other path keeps the plain, credential free behaviour.

The default of the production configuration is
`https://smart-mess-client.onrender.com`. **The default is not a
guarantee.** If the frontend of the deployment is served from another
address, the variable has to name that address, or the linking will
not work.

## What to check when something goes wrong

### A known failure of the frontend test suite

The frontend test suite has one failing test, and it is **not** part
of the licensing work.

`MenuInsightsRender.test.tsx > renders the analytics summary and every
tab` fails with `Cannot read properties of null (reading 'useState')`.

The cause is that the test renders a component that uses a hook, and
the server renderer of the repository cannot render one. The test
environment has no DOM, so the rendering check uses
`renderToStaticMarkup` of `react-dom/server`, and the two copies of
React that the module graph produces do not share their dispatcher:
the renderer writes the dispatcher into one copy and the component
reads it from the other, so the read returns `null`.

`CombinationAnalyticsPanel` is the only component of the menu
intelligence that uses a hook. Every other component of that area is
stateless, which is why every other rendering test passes.

The failure was confirmed to be **pre-existing**: the file was last
changed by `8a28413 feat: split menu intelligence into statistics and
AI insights views`, and no licensing commit has ever touched that
directory.

The fix belongs to the frontend test infrastructure and not to the
licensing work. The options that were tried and did **not** work are
`resolve.dedupe`, `server.deps.inline`, `ssr.noExternal` and an
explicit alias of the React package. A DOM environment would work, but
it is a new dependency.

### The licensing failures

| Symptom | What it usually means |
| --- | --- |
| The start reports that the activation page is not configured | `VITE_APPSUMO_ACTIVATION_URL` is not set in the build, or the frontend was not rebuilt. |
| The callback reports that the authorisation could not be completed | The Redirect URL of the Portal does not match `APPSUMO_REDIRECT_URI`. AppSumo refuses a mismatch with a `403`. |
| The backend does not start after the deployment | An encryption key or a lookup hash key is missing or malformed. The message names the key. |
| A licence is shown as waiting to be linked and cannot be confirmed | The flow expired. It is valid for fifteen minutes by default. Start again. |
| An owner is suspended and should not be | The licence was refunded. Check the licence status in the settings page of the owner. |
| The licence is not found after a linking | The encryption key or the lookup hash key was changed. The licence cannot be recovered without the key it was encrypted with. |

### The log

The licensing integration never logs a licence key, an access token
or the client secret. The global exception handler prints the whole
cause chain of an unexpected exception, so the cause of a failed
AppSumo call is kept **without its message**, because the message of
the underlying HTTP exception holds the requested URI, and the URI of
the Licensing API call holds the licence key in its path.

The type of the underlying failure is still kept, because that is
what tells an unreachable service from a refused request.

The JDK HTTP client logs the request line and every request header at
debug level. The AppSumo Licensing API is called with the licence key
in the path and the API key in a header, so that log line would carry
both secrets whenever debug logging was enabled. The level of
`sun.net.www.protocol.http.HttpURLConnection` is therefore raised
above debug in `application.properties`.
