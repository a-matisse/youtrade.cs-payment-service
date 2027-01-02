# Payment service

Creates hosted payment links and publishes provider notifications to the existing
Redis Stream (`youtrade-payment`, field `payload`). The consumer applies balance
updates and must handle redelivery idempotently by `project` and order `id`.

[Documentation, API changes and project instructions](docs/README.md)

## Payment projects

The supported project names are `lis-tm` and `twister-pay`.
`GET /payment/methods?project=twister-pay` returns the available methods as
a JSON array, for example `["HELEKET","PLATEGA"]`, or `[]` when no provider is configured.
The `project` parameter is required for this endpoint and all payment creation routes.
Missing or unknown names return HTTP 400. Creating a payment with a provider
that is disabled for the selected project returns HTTP 503.

In `application.yaml`, project credentials live under `youtrade.payment.lis-tm`
and `youtrade.payment.twister-pay`. Shared settings, including the provider API
URLs, live under `youtrade.payment.heleket`, `youtrade.payment.trybit` and `youtrade.payment.platega`.
Set credentials in `.env` for local runs or `default.env` for Docker Compose.

| Provider | `lis-tm` | `twister-pay` |
| --- | --- | --- |
| Heleket | `HELEKET_UUID`, `HELEKET_API` | `TWISTER_PAY_HELEKET_UUID`, `TWISTER_PAY_HELEKET_API` |
| TryBit | `TRYBIT_SHOP_ID`, `TRYBIT_API_KEY`, `TRYBIT_SECRET_KEY` | `TWISTER_PAY_TRYBIT_SHOP_ID`, `TWISTER_PAY_TRYBIT_API_KEY`, `TWISTER_PAY_TRYBIT_SECRET_KEY` |
| Platega | `PLATEGA_MERCHANT_ID`, `PLATEGA_SECRET` | `TWISTER_PAY_PLATEGA_MERCHANT_ID`, `TWISTER_PAY_PLATEGA_SECRET` |

Heleket requires a distinct merchant UUID per project and a payment API key.
Set `HELEKET_SHARED_API_KEY` when both merchants use the same key. A nonblank
project key takes precedence over the shared key. TryBit requires all three
fields and distinct credentials per project. A provider with missing required
fields is omitted from that project's available methods.

| Provider | Existing callback | Project callback |
| --- | --- | --- |
| Heleket | `/webhook/heleket` | `/webhook/heleket/{project}` |
| TryBit | `/webhook/trybit/notification` | `/webhook/trybit/{project}/notification` |
| Platega | — | `/webhook/platega/{project}` |

New Heleket invoices receive the project callback URL. The default API URL is
`https://api.rootpeek.com/v1`; set `HELEKET_BASE_URL` to override it and
`HELEKET_CALLBACK_URL` to override the callback base URL.
The Heleket webhook allowlist permits `91.227.144.71`, `31.58.216.51`,
`104.64.8.57` and `136.0.39.183`. Keep the first address until Heleket
confirms the January 3, 2027 switch. Apply the same list to any upstream IP filters.
Both invoice creation and lookup send a JSON POST with `merchant` and `sign`
headers. The service escapes slashes and signs the same UTF-8 JSON bytes it
sends. Webhook verification removes the body field `sign` before calculating
the expected signature with the documented JSON encoding.
[Request format](https://doc.heleket.hk/ru/general/request-format) ·
[Webhook verification](https://doc.heleket.hk/ru/methods/payments/webhook)

The service resolves callbacks on the existing URLs using the signature.
When Heleket projects share a key, it checks the invoice UUID and order ID
against the merchant's `/payment/info` response before publishing the event.
Set TryBit's notification URL per project in its dashboard. Forward the project
callback paths to the payment service in the reverse proxy. Keep the credentials
for previously issued invoices configured while their callbacks can still arrive.

Every new event carries the configured project name, for example:

```json
{"project":"twister-pay","id":"YOUR_ORDER_ID","amount":100.25,"type":"HELEKET","status":"COMPLETED"}
```

Update payment clients to send `project` on create requests before deploying
this service. Upgrade Redis consumers to route by `project` before enabling
both projects on the shared stream. Older events lack `project` and can be attributed to the
`lis-tm` during migration if they came from the original integration.

## TryBit API V2

Copy `.env.example` to `.env` and fill in `TRYBIT_API_KEY`, `TRYBIT_SHOP_ID` and
`TRYBIT_SECRET_KEY` from the project's **Integration & API** settings. `.env` and
`.env.*` are ignored by Git; `.env.example` contains no credentials. Spring loads
`.env` from the working directory as a properties file: use unquoted `KEY=value`
lines, without `export`. Environment variables take precedence over the file.
Redis settings are required to publish payment events.
Docker Compose currently loads `default.env`; put these variables there when
using Compose, or supply `.env` through the container's environment.

For `lis-tm`, configure the project notification URL in the TryBit dashboard:

`https://youtradecs.xyz/webhook/trybit/lis-tm/notification`

The notification URL is a **project setting**, not an invoice-creation parameter.
Both JSON (recommended) and `application/x-www-form-urlencoded` POSTBACKs are
supported, including a trailing slash on the callback URL.

New TryBit invoices are disabled for all projects. The methods list omits TryBit
and valid requests to `POST /payment/create/trybit` return HTTP 503.
Keep credentials configured for existing invoices and reconciliation.

The callback requires an unexpired HS256 JWT signed
with the project's secret key, then retrieves the invoice through the authenticated
TryBit API. The event's order, status and `amount_usd` come from that API response,
not from the untrusted notification. Cryptocurrency amounts are never used as USD.

| TryBit invoice status | Redis event status |
| --- | --- |
| `paid`, `overpaid` | `COMPLETED` |
| `created`, `partial` | `PENDING` |
| `canceled`, `failed` | `CANCELLED` |

Event example:

```json
{"project":"lis-tm","id":"YOUR_ORDER_ID","amount":100.25,"type":"TRYBIT","status":"COMPLETED"}
```

As with Heleket, the event amount is the original invoice amount (USD), including
for partial or excess payments. `partial` does not complete the payment. TryBit
documents POSTBACK delivery after invoice confirmation; these mappings do not
imply that it sends a webhook for every intermediate or canceled state.

A fallback poll checks the provider's invoice list every 60 seconds (fixed delay,
first run after 10 seconds) with each TryBit project's own API key. It scans
invoices created today and yesterday in UTC,
including invoices created before this service restart, and publishes `CANCELLED`
for `canceled` or `failed` invoices with a real order ID. It does not replay paid
or pending invoices from the history. Pagination uses batches of 100, with a safety
limit of 100 pages per project per pass. Reaching that limit produces a warning.

Cancellation events from polling and webhooks share a concurrent in-memory cache
keyed by project name and invoice UUID
through the common `TrybitPaymentService.processInvoice(...)` entry point. Invoice
validation, status mapping, cancellation deduplication and event publication are
separate steps; polling selects the `CANCELLATIONS_ONLY` processing mode.
The cache retains entries for three days. Redis failures do not populate it, so the next
poll retries publication. There is no new database. After a restart or across
multiple instances, a cancellation can be delivered again; the consumer must
deduplicate by project and order ID. Other repeated valid webhooks may also repeat events.

Set `TRYBIT_POLL_ENABLED=false` to disable the fallback, or adjust
`TRYBIT_POLL_INTERVAL_MS` (default `60000`). `TRYBIT_POLL_LOOKBACK_DAYS` accepts 1
or 2 (default 2). A polling failure is logged and retried on the next pass. Old
invoices outside this creation-date window are not checked by the fallback.
The consumer must recognize the new `TRYBIT` top-up type before deployment.

Authenticated notifications with a missing, blank, null or `None` order ID are
logged and acknowledged with HTTP 200 and an empty body. They do not trigger an
API lookup or a Redis event (and therefore do not trigger downstream WebSocket
notifications). Signature verification still applies to these notifications.

The callback returns HTTP 200 with `true` after Redis accepts a regular order event. Invalid
signatures return 401, malformed or mismatched orders 400, upstream failures or
unknown statuses 502. A project callback for disabled TryBit returns 503.
API and Redis failures prevent a successful payment acknowledgment.

Official contract:
[authorization](https://docs.trybit.com/api-reference-v2/authorization),
[create invoice](https://docs.trybit.com/api-reference-v2/create-invoice),
[invoice information](https://docs.trybit.com/api-reference-v2/invoice-information),
[POSTBACK](https://docs.trybit.com/api-reference-v2/postback).

## DMpay

For twister-pay configure TWISTER_PAY_DMPAY_API_KEY and TWISTER_PAY_DMPAY_WEBHOOK_SECRET.
Register the HTTPS URL ending in /webhook/dmpay/twister-pay in the DMpay dashboard.
Forward the raw body, X-DMpay-Signature and X-DMpay-Delivery without redirects.
Spring imports local .env. Build from a separate clean context containing only
Dockerfile, pom.xml, src, both schemas in `docs/tasks/PS-001/api/` and a dummy default.env containing
TWISTER_PAY_DMPAY_ENABLED=false. Dockerfile copies that file into the image.
Never build from a directory with live secrets. For Compose, keep docker-compose.yaml
and its runtime default.env in a separate deployment directory outside the build
context. Supply real keys only at runtime.
Set TWISTER_PAY_DMPAY_ENABLED=true only after [Steam Top-Up integration](docs/tasks/PS-005/api/changes.md).
Turning off creation keeps webhook and authenticated refresh available with both keys.
Keep Redis bindings for 30 days by default (DMPAY_INVOICE_RETENTION_DAYS).
Run the local fixture with `-Ddmpay.test.redis.port=<isolated-loopback-port>`.

## Platega

Configure a merchant ID and secret unique to each project and register its
public HTTPS callback in Platega. Invoice creation also requires the project's
HTTPS success and failure return URLs listed in [.env.example](.env.example).
With just the merchant ID and secret, the project can read quotes. Follow the
consumer and callback rollout order, then verify the method and RUB-to-USDT
quote with the issued merchant before enabling payments.

`GET /payment/rates?project=twister-pay&provider=PLATEGA&method=SBP` returns
the complete rate list for SBP, including the accounting RUB-to-USD rate.
It does not create an invoice. Platega invoices lock the quote used at
creation. The USD accounting equivalent uses nominal USDT-to-USD parity,
not a market USD quote or actual merchant settlement.
[HTTP and Redis contracts](docs/tasks/PS-004/api/changes.md)

## Finance reconciliation

[Wallet reconciliation](docs/tasks/PS-008/api/changes.md) adds project-scoped capabilities, balances and v2 history.
See the [OpenAPI examples](docs/tasks/PS-008/api/finance.openapi.json) and
[dedicated wallet settings](.env.example). Leave shared wallets unbound.
The Docker build also requires the PS-008 OpenAPI file for contract tests.

The existing Redis event can carry the confirmed amount paid by the customer and
a versioned `finance` block with merchant credit, currency, fees and identifiers.
It does not require an additional provider request. For period reconciliation,
use the read-only `GET /payment/finance/movements` endpoint with a project-specific
Bearer token and a separately configured cursor signing secret.

[Consumer contract](docs/tasks/PS-001/api/changes.md) ·
[Provider sources and limitations](docs/reference/payment-providers.md)

## Verification

Use JDK 25 and run `mvn test` for the MVC and signature checks. To additionally
exercise the real HTTP client against the local provider fixture, start:

```sh
postman simulation run postman/simulations/trybit.sim.yaml --port 18450 --no-history --output ndjson
```

Then, in another terminal:

```sh
mvn -Dtrybit.test.base-url=http://localhost:18450/trybit/v2 package
```

The simulation exercises both providers, including project-specific credentials,
Heleket callback URLs, signed JSON and invoice ownership with a shared key.
It also checks TryBit confirmation, USD mapping and upstream errors.
Finance tests verify the same movement ID in HTTP and the Redis event for each
provider and read the second TryBit page. Redis writes are mocked and their payload
is asserted. The [saved Postman collection](postman/collections/payment-finance/)
can also run against the packaged service backed by the same local simulation.
[Local finance QA](docs/tasks/PS-001/testing/results.md)

The Platega HTTP contract test starts an in-process provider fixture and never
uses a real account. To run the Platega stream transition and replay tests as well,
start an isolated Redis on loopback and set `-Dplatega.test.redis.port=<port>`.
Those tests are skipped without the port. [Platega QA](docs/tasks/PS-004/testing/results.md)

The separate `mvn -Dtrybit.live-check=true -Dtest=TrybitLiveApiTest test` check reads
credentials from `.env` and creates **one new unpaid USD 1.00 invoice per run** at
the real provider, then reads it back. It never pays an invoice or writes to Redis.
It is disabled by default.

An earlier single-project live check created and retrieved TryBit invoice
`INV-SRDS4ITE`. Multi-project configuration is verified with local fixtures.
