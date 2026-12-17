# AppSumo Licensing

How the AppSumo licence is connected to a Smart Mess, and why the flow
is shaped the way it is.

The document is the reference for the licensing implementation. It
covers the verified AppSumo contract, the OAuth account linking flow,
the concurrency rules the code relies on, and the configuration the
deployment needs.

## Contents

- [The verified AppSumo contract](#the-verified-appsumo-contract)
- [What AppSumo does not provide](#what-appsumo-does-not-provide)
- [The account linking flow](#the-account-linking-flow)
- [The state model](#the-state-model)
- [The correlation ticket](#the-correlation-ticket)
- [CORS](#cors)
- [Concurrency and lock order](#concurrency-and-lock-order)
- [The reconciliation](#the-reconciliation)
- [Entitlements](#entitlements)
- [Revocation](#revocation)
- [Configuration](#configuration)
- [What is deliberately not built yet](#what-is-deliberately-not-built-yet)

The deployment guide is a separate document:
[AppSumo Licensing — Release Guide](APPSUMO_LICENSING_RELEASE.md). It
lists the environment variables, the Partner Portal configuration, the
deployment order and the end to end verification.

## The verified AppSumo contract

Everything in this section was verified against the official AppSumo
documentation and the published AppSumo partner guide. It is not
inferred from a third party example.

| Claim | Source |
| --- | --- |
| The OAuth redirect is initiated by AppSumo, not by the partner. The customer activates a licence on AppSumo, AppSumo consents and redirects to the registered OAuth Redirect URL with `?code=`. | [Connect to AppSumo](https://docs.licensing.appsumo.com/licensing/licensing__connect.html), [OAuth getting started](https://docs.licensing.appsumo.com/licensing/licensing__getting_started.html) |
| The token endpoint is `POST https://appsumo.com/openid/token/`. | [OAuth getting started](https://docs.licensing.appsumo.com/licensing/licensing__getting_started.html) |
| The token request takes `client_id`, `client_secret`, `code`, `redirect_uri` and `grant_type=authorization_code`. The `redirect_uri` has to match the registered one exactly. | [OAuth next steps](https://docs.licensing.appsumo.com/licensing/licensing__next_steps.html) |
| The token response carries `access_token`, `token_type` (`bearer`), `expires_in` (`3600`), `refresh_token` and `id_token`. | [OAuth getting started](https://docs.licensing.appsumo.com/licensing/licensing__getting_started.html) |
| The OAuth licence endpoint is `GET https://appsumo.com/openid/license_key/?access_token=…`. It answers with `license_key`, `status` and `scopes`. | [OAuth next steps](https://docs.licensing.appsumo.com/licensing/licensing__next_steps.html) |
| The licence status is one of `active`, `inactive` or `deactivated`. | [Licensing API reference](https://docs.licensing.appsumo.com/api/api__license.html) |
| The Licensing API v2 base is `https://api.licensing.appsumo.com/v2/`. The API key travels in the `X-AppSumo-Licensing-Key` header. | [API getting started](https://docs.licensing.appsumo.com/api/api__getting_started.html) |
| `GET /v2/licenses/:license_key` answers with the licence, including a `tier` and ISO-8601 `created_at` and `updated_at`. | [Licensing API reference](https://docs.licensing.appsumo.com/api/api__license.html) |
| The Licensing API is limited to 20 requests per minute. | [API overview](https://docs.licensing.appsumo.com/api/api__overview.html) |
| The API key **is** the webhook private key. | [Licensing guide](https://docs.licensing.appsumo.com/) |
| A `401` from the licence endpoint means the access token expired. A `403` means a mismatched `redirect_uri`, a used or expired `code`, or wrong credentials. | [OAuth next steps](https://docs.licensing.appsumo.com/licensing/licensing__next_steps.html) |

### Two consequences for the implementation

**The tier does not come from the OAuth response.** The OAuth licence
response has no tier. The tier is read from the Licensing API, which
is a separate call with the API key. The tier is therefore a nice to
have at staging time: a failure of that call does not stop the flow,
and the tier is read again when the licence is confirmed.

**The access token expires after an hour, and that does not matter
here.** The token is used once, inside the callback, to read the
licence. The licence is stored, not the token. No refresh token is
needed for the v1 linking flow, so none is stored and none is
refreshed.

## What AppSumo does not provide

These three absences shape the whole design. Each one was verified,
not assumed.

**There is no partner constructed authorization URL.** No official
source describes an endpoint the partner calls to start an OAuth flow
against AppSumo. The partner cannot start the flow itself. AppSumo
starts it, when the customer activates a licence.

**There is no `state` parameter.** AppSumo neither sends a `state` to
the partner nor returns one in the callback. The classic OAuth
round trip, where the partner generates a `state`, sends it and gets
it back, is not available here.

**There is no email in the OAuth response.** The response carries the
licence key, not the identity of the customer. A licence therefore
cannot be attached to an account from the OAuth response, and a
webhook never carries an email either, so an account is never inferred
from an AppSumo payload.

The first two absences are why the flow has a partner issued ticket and
two stages. The third is why the licence belongs to a Mess and has to
be confirmed by an authenticated owner.

## The account linking flow

Registration by email and password stays the primary way into Smart
Mess. Linking a licence is optional.

There are two ways a customer reaches the licence.

### The customer activates a licence on AppSumo

This is the way the AppSumo documentation describes, and it is the
one a customer who bought on AppSumo uses. AppSumo starts the OAuth
flow, so there is no partner state when the callback arrives.

```
AppSumo  Backend                                      Database
   |          |                                            |
   | GET /api/appsumo/oauth/callback?code=...              |
   |----------->|                                            |
   |          | exchange the code for a token              |
   |          | read the licence with the token            |
   |          | read the tier from the Licensing API       |
   |          |                                            |
   |          | stage the licence, encrypted, bound to     |
   |          | no owner                                   |
   |          |-------------------------------------------->|
   |          |                                            |
   | 302 to the frontend, handoff token in the fragment   |
   |<----------|                                            |
```

The customer then signs up or logs in. The licence is linked to the
account they authenticated with, and only then:

```
Customer  Frontend            Backend                     Database
   |          |                    |                          |
   |          | POST /api/auth/owner/login (or register)    |
   |          |-------------------->|                          |
   |          |                    |                          |
   |          | POST /api/appsumo/license/link/claim        |
   |          |-------------------->|                          |
   |          |                    | bind the flow to the     |
   |          |                    | owner, then link the     |
   |          |                    | licence                  |
   |          |-------------------------------------------->|
```

The handoff token travels in the URL fragment of the redirect. A
browser never sends a fragment to a server, so the token cannot be
blocked by a cookie policy and it does not travel in a request line,
in a referer header or in an access log.

The frontend reads the fragment when the application starts and
removes it from the address bar with `history.replaceState` before it
does anything else. The token then travels in the body of the
authenticated claim.

The owner is taken from the authenticated session, so the licence is
linked to the account of the person who signed in, and never to the
account of whoever captured the token. The handoff token is not an
authentication credential and is never used as one.

The token is taken once. It is captured when the application starts,
because a customer who already has an account goes from the signup
page to the login page and React Router does not carry a fragment
across that navigation, and it is handed out once, because React
StrictMode mounts every component twice and a customer who signs in
twice would otherwise present the same token twice.

### Why the fragment and not a cookie

The token used to travel in a `SameSite=None` cookie. The claim is a
cross site request, and a browser that blocks third party cookies did
not deliver that cookie. The claim was therefore refused before it
ever reached the service, and the staged licence was never linked.

A URL fragment has no such dependency. It also keeps the token out of
every server that might see a request line or a referer header.

### Recovering a licence whose handoff credential was lost

A customer whose token was lost cannot recover it, because only a
SHA-256 hash of the token was stored. There are two ways to recover.

**The ordinary way.** The customer goes back to AppSumo and
authorises again. AppSumo redirects the browser to the callback, and
the callback finds the flow that already holds the licence and issues
a fresh token for it. The licence is not staged a second time, and
the previous credential is dead.

This is what the **Resume AppSumo Activation** button in the settings
does. It sends the customer to AppSumo.

**The explicit way.** `POST /api/appsumo/license/link/resume` takes a
fresh AppSumo authorization code, finds the flow that holds the
licence AppSumo returns, and rotates its token.

The AppSumo account is the proof of ownership in both cases. The
identifier of the flow is never required, because it is a sequential
database identifier that a customer has no way of learning and that a
caller could enumerate. It is only used to refuse a request that names
a different flow.

Only an **unbound** flow is ever resumed. A flow that an owner has
already claimed belongs to that owner, and its credential is never
rotated. A binding is committed before the licence is linked, so a
flow whose link failed stays bound and staged; rotating its credential
would leave it in a limbo that nobody can resolve, because a bound
flow is refused and the old token would be dead.

An expired flow is not extended either, because a resumption of an
expired flow would keep the staged licence alive for ever, one
extension at a time.

The rotation overwrites the stored hash, so the previous credential is
dead the moment the new one exists. The encrypted licence and its
lookup hash are preserved, so no licence is duplicated and no AppSumo
licence is touched.

### The owner links a licence from the settings page

This is the internal flow. It is kept, because an owner who bought
the licence elsewhere, or who wants to move a licence to another
mess, starts the linking from the settings page.

### Stage one, the owner starts the linking

```
Owner  Frontend            Backend                     AppSumo
  |       |                    |                          |
  |       | POST /api/appsumo/license/link/start          |
  |       |-------------------->|                          |
  |       |                    |                          |
  |       |                    | lock the owner row       |
  |       |                    | supersede the older flow |
  |       |                    | create the PENDING flow  |
  |       |                    |                          |
  |       | 204 + Set-Cookie   |                          |
  |       |<--------------------|                          |
  |       |                    |                          |
  |       | redirect the owner to the activation page     |
  |       |------------------------------------------>|
```

The backend answers `204 No Content`. It does not return the ticket in
the body. The ticket travels in an `HttpOnly` cookie, so a script on
the page cannot read it.

The owner is then sent to `APPSUMO_ACTIVATION_ENTRY_URL`. That is the
AppSumo page the customer activates the licence from. AppSumo then
redirects back to the registered OAuth Redirect URL.

### Stage two, AppSumo calls the callback

```
AppSumo  Backend                                      Database
   |          |                                            |
   | GET /api/appsumo/oauth/callback?code=...              |
   |----------->|                                            |
   |          | exchange the code for a token              |
   |          | read the licence with the token            |
   |          | read the tier from the Licensing API       |
   |          |                                            |
   |          | lock the flow row                          |
   |          | reject the flow if it was superseded       |
   |          | store the licence encrypted, as STAGED     |
   |          |                                            |
   |          | 302 back to the frontend, cookie cleared   |
   |<----------|                                            |
```

The callback is the only public endpoint of the flow. It correlates
itself with the pending flow through the ticket in the cookie, and it
never links anything. It only stages the licence, encrypted, on the
pending flow.

### Stage three, the owner confirms

```
Owner  Frontend            Backend                     Database
  |       |                    |                          |
  |       | GET /api/appsumo/license/link/pending         |
  |       |-------------------->|                          |
  |       |  the staged licence, masked                   |
  |       |<--------------------|                          |
  |       |                    |                          |
  |       | POST /api/appsumo/license/link/confirm         |
  |       |-------------------->|                          |
  |       |                    | lock the flow row        |
  |       |                    | lock the owner row       |
  |       |                    | lock the key row         |
  |       |                    | lock the mess row        |
  |       |                    | lock the licence row     |
  |       |                    |                          |
  |       |                    | read the current status  |
  |       |                    | and tier from AppSumo    |
  |       |                    |                          |
  |       |                    | create the licence       |
  |       |                    | create the key           |
  |       |                    | reconcile                |
  |       |                    | confirm the flow         |
  |       |                    |                          |
  |       | 200, linked        |                          |
  |       |<--------------------|                          |
```

The confirmation is the only step that links a licence, and it only
runs for an authenticated owner. The callback never issues a JWT. This
is account linking, not registration and not a login.

The staged licence is shown to the owner in a masked form, so the
complete key never leaves the server.

## The state model

The flow status is an explicit column, `flow_status`, rather than an
inference from `consumed_at`. A flow that was confirmed and a flow
that expired are different outcomes, and only a confirmed flow may
report that a licence is linked.

| Status | Meaning | Can it be confirmed? |
| --- | --- | --- |
| `PENDING` | The owner started a linking attempt and no callback arrived yet. | No. |
| `STAGED` | The callback staged a licence. The owner may confirm it. | Yes, while it has not expired. |
| `CONFIRMED` | The licence was linked. | It is idempotent for the owner who confirmed it. |
| `EXPIRED` | The flow passed its expiry before it was confirmed. | No. It never reports a linked licence. |
| `SUPERSEDED` | A newer attempt of the same owner replaced this flow. | No. |

The transitions are:

```
PENDING ──▶ STAGED ──▶ CONFIRMED
   │           │
   │           ├──▶ EXPIRED      (the staging sweep)
   │           │
   │           └──▶ SUPERSEDED   (a newer attempt of the same owner)
   │
   └──▶ SUPERSEDED               (a newer attempt of the same owner)
```

Every transition to a terminal status clears the staged material. The
lookup hash of the staged licence is cleared as well, so a row that
can no longer be confirmed never occupies the lookup hash of a key.

A confirmation of an `EXPIRED` or a `SUPERSEDED` flow is refused, and
the refusal never reports a linked licence. Only a `CONFIRMED` flow
returns `linked: true`.

## The correlation ticket

The ticket is the answer to the two absences at once: AppSumo returns
no `state`, and the backend has no server side session.

A ticket is 32 bytes of `SecureRandom`, encoded as base64url without
padding. The backend stores only the hash of the ticket, so a dump of
the table does not yield a usable ticket.

The ticket travels in a cookie:

| Attribute | Value | Why |
| --- | --- | --- |
| `HttpOnly` | on | A script on the page cannot read it. |
| `Secure` | on in production | The ticket must not travel over plain HTTP. |
| `SameSite` | `Lax` | The callback is a top level navigation from AppSumo, which `Lax` allows. |
| `Path` | `/api/appsumo` | The cookie is only sent to the AppSumo endpoints. |
| `Max-Age` | the expiry of the flow | The cookie dies with the flow. |

The callback clears the cookie as soon as it has staged the licence.

### Why the cookie alone is not enough

The cookie protects the ticket, not the decision. An attacker who can
make a victim visit a URL can make the victim send the cookie, which
is what login CSRF does. So the ticket identifies the flow, and the
**owner** authorises the link, in a separate step, in a separate
request, with the bearer token.

Two things follow:

- The callback never links anything. It only stages, and only for a
  flow that the ticket names.
- The confirmation checks that the owner of the flow is the owner who
  is asking. A flow of another owner is refused without revealing
  anything about it.

The ticket is also single use. A callback for a flow that is already
`STAGED` returns the staged licence unchanged, because the
authorization code is single use and cannot be exchanged a second
time.

## CORS

The credentialed CORS configuration is scoped to the AppSumo paths
only. The general configuration does not allow credentials.

**This depends on registration order.** `UrlBasedCorsConfigurationSource`
returns the *first* mapping that matches, in the order the mappings
were registered. It does not merge them and it does not prefer the
more specific one. A general `/**` registered before `/api/appsumo/**`
would shadow the AppSumo mapping completely.

`CorsConfig` therefore registers the AppSumo mapping first and the
general mapping second. There is a test that fails if the order is
reversed.

## Concurrency and lock order

The licensing code takes part in several transactions that can run at
the same time. They contend for rows, and a cycle in the lock order
would deadlock them.

The canonical order is:

| Transaction | Locks, in order |
| --- | --- |
| `startLink()` | the owner row, then the flow rows of the owner |
| `stage()` | the owner row, then the flow row |
| `confirmLink()` | the owner row, then the flow row, then the key row, then the licence row, then the mess row |
| `link()` on its own | the key row, then the licence row, then the mess row |
| `reconcileIfLinked()` | the unmatched record, then the key row, then the licence row |
| the revocation | the owner row, and nothing else |
| webhook processing | the unmatched record **or** the key row, never both |

The four tables of rows that matter are the flow, the owner, the key
and the unmatched record, and each transaction takes at most one of
them together with the rows below it. The revocation takes the owner
row and nothing else, so it can never form a cycle with anything.

The reconciliation is the only place that takes the unmatched record
and the key row together, and it always takes them in that order. The
webhook and the confirmation each take at most one of the two.

**The revocation takes the owner row and nothing else.** That keeps
it out of the order of every other transaction, so it can never form
a cycle with anything.

**The linking path does not lock the owner row.** An earlier version
did, so that the order of the linking path would match the order of
the OAuth confirmation. It was wrong. The revocation runs in its own
transaction, and that transaction would wait for the owner row that
its own caller holds, while the caller waits for the reconciliation
that the revocation follows. The linking path therefore locks the key,
the licence and the mess, and the owner row is left to the revocation
and to the OAuth confirmation.

**The revocation has two variants.** The one that joins the caller's
transaction is used where the caller changed the licence, because that
transaction may already hold the owner row. The one that opens a
transaction of its own is used from the after commit callback, which
runs while the transaction that produced the licence is completing. A
method that joined that transaction would run its locking read on a
transaction that has already committed.

**A cycle would have been:** the linking path holding the key row and
waiting for the owner row, while the revocation held the owner row and
waited for the key row.

**The owner row is the stable per owner lock, and it is always the
first one.** A locking read of the flow rows of an owner would lock
nothing while no row matches, so two concurrent starts would both
create an actionable flow. The owner row always exists, so the lock is
always acquired and the two attempts serialise. The second one
supersedes the first.

It is also the first row of every transaction of the flow, because a
start takes the owner row and then updates the flow rows of the owner.
A callback or a confirmation that took the flow row first and then
wanted the owner row would deadlock with it. They therefore read the
flow row **without** a lock to find out which owner it belongs to, lock
the owner row, and only then lock the flow row and re-read its status.

This was a real deadlock, and it was found by the MySQL integration
suite. The test forces the interleaving rather than leaving it to
chance, and it fails with a deadlock error when the order is wrong.

**The mess row is the stable per mess lock.** The same reasoning
applies to the licence of a mess: a locking read of the licence row
would lock nothing while the licence does not exist yet.

**The reads are current reads.** A pessimistic read in InnoDB is a
current read, so it sees the latest committed data rather than the
snapshot the transaction started with. A plain read would let a
concurrent link that committed after the snapshot go unnoticed, and two
links to the same mess would both create a licence. This was a real
defect during the implementation, and the locking reads are what
prevent it.

**The confirmation and the licence are committed together.** The flow
is confirmed in the transaction of the link, with a mandatory
propagation. Confirming it in a separate transaction would commit the
confirmation before the licence existed, and a concurrent confirmation
would then find the flow confirmed and return before the licence was
linked.

## The reconciliation

A webhook for a licence key that is not linked yet is recorded as an
unmatched event, with the ordering watermark of the event. It is
acknowledged rather than rejected, because rejecting a validly signed
delivery makes AppSumo retry the same body.

When the licence is linked afterwards, the unmatched record has to be
transferred onto the linked key. This is the reconciliation.

**It runs after the commit, never inside the linking transaction.** The
linking transaction already holds the key row lock, and the
reconciliation needs the unmatched record lock as well. Taking the two
in opposite orders in two transactions is a deadlock. The
reconciliation therefore runs in its own transaction, after the
commit, where it takes the unmatched record before the key.

**Both producers schedule it.** The webhook schedules it after it
writes an unmatched event, and the link schedules it after it commits a
licence. Whichever commits last wins the race, and the reconciliation
reads the current state of both rows, so the watermark is transferred
correctly in either order.

**The sweep is the durable net.** An after commit callback is lost if
the process stops between the commit and the callback. The
reconciliation sweep reads the records that are still unreconciled and
retries them every `APPSUMO_RECONCILIATION_SWEEP_MINUTES`. A
reconciliation that was missed is therefore not lost.

**The watermark is the authority.** The reconciliation only transfers a
watermark that is newer than the one the key already carries, so a
reconciliation can never move a key backwards. The webhook path is the
only writer of the watermark.

**The licence follows the key.** A deactivation transferred onto a key
also revokes the licence of that key, with the same rule the webhook
applies: a key that an upgrade already replaced does not revoke its
replacement.

## Entitlements

### The messes that are not on AppSumo

A mess that never linked a licence is **not** restricted by the
integration. It gets the tier `NONE`, and the limits of `NONE` are the
limits the application applied before the licensing integration
existed.

That is true for the whole of the tier table, because every tier is
unlimited by default. The mechanism is enforced, so a limit takes
effect as soon as one is configured.

Two rules make the default safe:

- **`app.licensing.none.*` is the fallback of every unknown tier.** A
  licence of a tier the application does not know, such as a tier 4
  that AppSumo adds later, gets the limits of `NONE` and not the
  limits of the highest known tier.
- **A disabled integration changes nothing.** When
  `APPSUMO_ENABLED` is `false`, the resolver returns the tier `NONE`
  for every mess, whatever the tier configuration says. A
  configuration that was written while the integration was on cannot
  take anything away from a mess while the integration is off.

A mess with a licence that was refunded is a different case. It is
suspended, so it loses access entirely, and the revocation is
enforced by the status of the owner rather than by the entitlement.
See [Revocation](#revocation).

**The decision that is still open:** whether a mess that is not on
AppSumo keeps its full access forever, or whether the tiers are meant
to differentiate the paid tiers only, with the unlinked mess keeping
what it has. The implementation does the latter today, and changing
it is a change of the limits of `app.licensing.none.*` and not a
change of the code.

A licence turns into an entitlement, and the entitlement is what the
application checks. The resolver is the single place where that
happens, so the rules cannot drift apart.

### The limits are configuration, not code

The limits of a tier live in `app.licensing.*`, because they are a
commercial decision and not a property of the code. A tier is changed
by a configuration change and not by a release.

**Every tier is unlimited by default.** That is deliberate. The
pricing intent of the tiers has not been decided yet, and a licence
may not take anything away from a mess that already had it. Setting a
limit is an explicit, deliberate act.

The tier of a licence is the integer that AppSumo reports, so a
licence of tier 2 uses the limits of `app.licensing.tier2.*`. The
mapping is `TIER_<n>`, and a tier the application does not know, such
as a tier 4 that AppSumo adds later, falls back to the limits of
`none`, so a new tier never silently gains access.

The exact configuration of a tier is four properties:

```properties
app.licensing.tier1.max-customers=-1
app.licensing.tier1.max-history-months=-1
app.licensing.tier1.menu-intelligence-enabled=true
app.licensing.tier1.advanced-insights-enabled=true
```

A negative number means "no limit". The limits that the application
reads are `max-customers` and `max-history-months`, and the two
switches are `menu-intelligence-enabled` and
`advanced-insights-enabled`.

### What a licence grants

| Rule | Behaviour |
| --- | --- |
| No licence | The tier of a mess without a licence, which is unlimited. |
| An active licence | The tier of the licence. |
| A deactivated licence | Nothing. A refunded licence never keeps the limits of a paid tier. |
| An inactive licence | Nothing. A licence that was never activated grants nothing. |
| An unknown tier code | Nothing. A tier the application does not know never silently gains access. |

### What is enforced

| Rule | Where |
| --- | --- |
| The customer limit | `AuthServiceImpl.registerCustomer()`, in the same transaction as the registration, so two concurrent registrations cannot both pass the check. |
| The AI history limit | `MenuIntelligenceServiceImpl.resolveHistoricalWindow()`. The tier can only shorten the window, never extend it. |
| The AI | `MenuIntelligenceTriggerService.triggerAnalysis()`. The check is there rather than in the controller, because the scheduler reaches the analysis through the same path. |
| The advanced insights | `InsightsServiceImpl.getMonthlyInsights()`. |

The scheduler skips a mess whose tier does not allow the AI, so that
the AI budget of the application is not spent on a mess that is not
entitled to it.

### The refusal

A tier refusal is a commercial answer and the owner has to be able to
act on it, so it returns a **403 with a message** that names the
feature and tells the owner to upgrade the licence. It is a
`LicenseEntitlementException`, not a generic access denied exception,
because the generic refusal of that exception is right for a
permission problem and must not leak why the access was denied.

## Revocation

A deactivated licence **suspends the owner of the mess**. It has to,
otherwise a refunded licence would keep working.

The suspension is a status change and nothing else. Every
authentication path of the application resolves the account from the
database, so the status change reaches all three:

| Path | How it is refused |
| --- | --- |
| The login | `AuthServiceImpl.loginOwner()` refuses an owner that is not active. |
| An existing token | `JwtAuthenticationFilter` resolves the account on every request, so the token stops working on the next request. No token blacklist is needed. |
| A WebSocket connection | `WebSocketAuthInterceptor` resolves the account on CONNECT, so the connection is refused. |

The status uses the **`SUSPENDED` value** of `MessOwnerStatus`,
which is distinct from the existing `INACTIVE` value. `INACTIVE` is
an administrative suspension, which only a person may undo, and
`SUSPENDED` is a commercial suspension, which a reactivation of the
licence undoes. Keeping them apart matters, because a reactivation
must never silently enable an account that a person disabled on
purpose.

The column is a `VARCHAR(20)`, so **no migration is needed** for the
new value.

**No customer data is touched.** A suspension never deletes a
customer, a bill, a meal record or a payment. The data of a refunded
mess stays exactly where it is, so a reactivation restores the mess
with its history intact.

A reactivation restores the owner. It only does so when the licence is
active again, so a licence that is still deactivated restores nothing,
and it never restores an owner that was suspended administratively.

The suspension is idempotent, so a repeated delivery does not change
anything. A deactivate for a key that an upgrade already replaced does
not suspend the owner, because the replacement key is still active.

### The lock order of the revocation

The revocation locks the **owner row and nothing else**. The
reconciliation defers it to after its own commit, and the linking path
does not lock the owner row at all. Locking the owner row inside the
reconciliation would have placed it after the key row, while the
OAuth confirmation takes the owner row before the key row, and the two
would have deadlocked.

The revocation runs in two variants, because the two callers are in
different places. The variant that joins the caller's transaction is
used when the caller already holds the locks. The variant that runs in
a transaction of its own is used from the after commit callback of the
reconciliation, where the transaction of the caller has already
ended.

The revocation never reads the licence. The caller decides which mess
is affected and passes the mess id, because the licence is detached by
the time the after commit callback runs, and reading its lazy
association there would fail. A failure in that callback would be
swallowed, and the licence would stay revoked while the owner kept
using the application.

## Configuration

| Variable | Required | Purpose |
| --- | --- | --- |
| `APPSUMO_ENABLED` | yes | Turns the integration on. |
| `APPSUMO_PRIVATE_KEY` | yes | The webhook private key. It is also the API key of the Licensing API. |
| `APPSUMO_ENCRYPTION_KEY` | yes | 32 bytes, base64. Encrypts the licence keys at rest. |
| `APPSUMO_LOOKUP_HASH_KEY` | yes | At least 32 bytes, base64. Computes the lookup hash. Independent of the encryption key. |
| `APPSUMO_CLIENT_ID` | yes | The OAuth client id from the Partner Portal. |
| `APPSUMO_CLIENT_SECRET` | yes | The OAuth client secret from the Partner Portal. |
| `APPSUMO_REDIRECT_URI` | yes | The registered OAuth Redirect URL. It has to match the Portal exactly. |
| `FRONTEND_URL` | yes | The address of the Smart Mess frontend. The OAuth callback redirects the browser back to it. |
| `CORS_ALLOWED_ORIGINS` | yes | The origins that may reach the API with a browser, comma separated. The credentialed CORS response is scoped to the AppSumo paths, but the origins themselves are shared by every path. |
| `APPSUMO_ACTIVATION_ENTRY_URL` | no | The AppSumo page a customer activates a licence from. The **frontend** owns the redirect to it, so the backend does not read this value. It is kept for the deployments that already set it. |
| `APPSUMO_SECURE_COOKIES` | in production | `true` in production, `false` for local development over plain HTTP. |

The frontend needs the activation page as well:

| Variable | Purpose |
| --- | --- |
| `VITE_APPSUMO_ACTIVATION_URL` | The AppSumo page a customer activates a licence from. The owner is sent there, because AppSumo initiates the redirect. It is only used by the internal linking flow, the one an owner starts from the settings page. A customer who activates a licence on AppSumo reaches the callback directly and never uses this value. |

The endpoints themselves are constants of the AppSumo contract and are
not meant to be changed. They are configurable only so that a test can
point the client at a stub.

### The tier limits

| Property | Meaning |
| --- | --- |
| `app.licensing.none.*` | The limits of a mess without a licence. |
| `app.licensing.tier1.*` | The limits of the first paid tier. |
| `app.licensing.tier2.*` | The limits of the second paid tier. |
| `app.licensing.tier3.*` | The limits of the third paid tier. |

Each tier has `max-customers`, `max-history-months`,
`menu-intelligence-enabled` and `advanced-insights-enabled`. A
negative number means "no limit".

### Partner Portal setup

1. Register the product and obtain the API key, which is also the
   webhook private key.
2. Register the OAuth Redirect URL. It has to match
   `APPSUMO_REDIRECT_URI` exactly, including the scheme, the host and
   the path. A mismatch is refused with a `403`.
3. Set the activation entry URL, so that the owner knows where to go.

### Secrets in the logs

The JDK HTTP client logs the request line and every request header at
debug level. The AppSumo Licensing API is called with the licence key
in the path and the API key in a header, so that log line would carry
both secrets whenever debug logging was enabled. The level of
`sun.net.www.protocol.http.HttpURLConnection` is therefore raised
above debug in `application.properties`.

There is a second route, and it is the one that bites in production.
The exception of the underlying HTTP client puts the requested URI
into its message, and the global exception handler prints the whole
cause chain of an unexpected exception. The URI of the Licensing API
call holds the licence key in its path, and the URI of the OAuth
licence endpoint holds the access token in its query, so every outage
of the licensing service would have put a licence key or an access
token into the log.

The cause of a failed call is therefore kept **without its message**.
The type of the failure is still available to an operator, because
that is what tells an unreachable service from a refused request.

## What is deliberately not built yet

This milestone is the licensing foundation. The following is
deliberately absent, and none of it should be added by accident:

- **No tier limits in the default configuration.** The mechanism is
  there and it is enforced, but every tier is unlimited until the
  pricing intent is decided. See [Entitlements](#entitlements).
- **No automatic accounts.** A webhook never creates a Mess or a
  MessOwner, and a licence is never attached to an account from an
  AppSumo payload.
- **No licence dashboard.** The licence appears in one place, the
  owner settings. There is no licence management, no key history
  screen and no support console.
- **No refresh token.** The access token is used once, inside the
  callback, and the licence is stored rather than the token.
