# XM / MT5 Read-Only XAUUSD Bridge — Integration Contract

Status: DESIGN ONLY. No relay endpoint is deployed and the Android app is not connected to XM by this document.

## Goal
Provide GOLD AI NUCLEAR with one broker-originated XAUUSD stream for the displayed quote and OHLC candles. The source must be a read-only Expert Advisor running in an XM-connected desktop MT5 terminal (or an explicitly approved VPS). The Android app must never receive or store the XM trading password.

## Data path
XM MT5 terminal -> read-only MQL5 EA -> authenticated HTTPS relay -> Android app.

The relay is not implemented or provisioned yet. Do not put a guessed URL in the app, do not label Biquote as XM, and do not switch production feed until the relay is deployed and validated end-to-end.

## Read-only boundary
- EA may read SymbolInfoTick and CopyRates only.
- EA must not include or call CTrade, OrderSend, PositionOpen, OrderModify, OrderClose, or any trade execution API.
- No account password, investor password, account number, or trading token is embedded in source or Android resources.
- Relay authentication uses a separate revocable bridge credential, not an XM credential.
- HTTPS only. Reject plain HTTP in production.
- MT5 WebRequest requires the relay origin to be explicitly allow-listed in terminal settings.

## Quote message
One JSON object per accepted tick:
```json
{
  "schema": "gold-xm-bridge.v1",
  "type": "quote",
  "symbol": "XAUUSD",
  "bid": 0,
  "ask": 0,
  "time_msc": 0,
  "source": "XM_MT5"
}
```
Values above are schema placeholders, not market prices. Use the broker's exact symbol configured for the terminal; map suffix/prefix symbols explicitly and never silently substitute another instrument.

## Candle message
Publish completed bars only, separately for M1, M5, M15, M30, H1, H4, D1. Each bar includes timeframe, broker bar-open timestamp, open, high, low, close, tick volume, and a completed=true flag. Do not synthesize OHLC from sparse ticks or mix quote providers.

## Relay / app acceptance gates
1. TLS certificate validation and bridge-token authentication pass.
2. Relay rejects missing/invalid token, wrong symbol, malformed JSON, non-positive or crossed bid/ask, invalid OHLC, and timestamps too far in the future.
3. Android verifies source identity, quote age, monotonic timestamps, bid/ask spread, and candle completeness.
4. Header quote, chart, and signal engine consume the same accepted XM snapshot.
5. On disconnect, stale quote, symbol mismatch, or incomplete bars: show FEED UNAVAILABLE / WAIT; never fall back silently while displaying an XM label.
6. Record feed provenance and last-update age in diagnostics.
7. Verify with captured XM MT5 tick and candle samples, then run Android unit tests, APK build, install/launch smoke test, and UI evidence checks.

## Deployment dependency
A continuously available MT5 desktop terminal is required. Since MT5 Android does not run Expert Advisors, an always-on desktop or VPS is needed for uninterrupted updates. VPS provisioning or any paid service requires the user's explicit approval before purchase or activation.

## Current state
- Android feed currently uses Biquote's indicative MT5-derived feed.
- No official public XM retail quote API has been verified for this app.
- This contract is not proof of an XM connection and does not authorize trading.

## EA prototype added
Source: `GoldXmReadOnlyBridge.mq5` in this directory.

- Reads the configured broker symbol with `SymbolInfoTick`.
- Publishes completed bars only using `CopyRates` at shift 1 for M1/M5/M15/M30/H1/H4/D1.
- Uses two operator-supplied HTTPS endpoint inputs and a separate relay-only bearer token.
- Does not contain trading/order APIs and does not contain XM account credentials.
- The exact symbol must match the symbol shown by the connected XM MT5 terminal (some account types may use a suffix).

Before running: compile in MetaEditor, add the relay HTTPS origin to MT5 Tools -> Options -> Expert Advisors -> Allow WebRequest, and configure the quote URL, candle URL, and relay token. Do not invent endpoint paths: the relay implementation must publish and document those paths first.

**Validation status:** source committed as a prototype only. It has not yet been compiled by MetaEditor, exercised against a live XM terminal, or tested against a deployed relay. It is not ready to connect to the production Android app.

## Historical OHLC bootstrap
The EA now defaults to publishing a 400-bar completed-candle batch for each timeframe (configurable from 220 to 1000). It sends a `candle_batch` JSON message once per timeframe, then sends newly completed bars as individual `candle` messages. A timeframe is not marked initialized unless the requested history count is available and the relay accepts the batch. The relay must support both message types and preserve the supplied chronological bar order.

**Compatibility note:** this extends the initial contract. The relay endpoint must validate and accept `type=candle_batch` before this EA can be used. No deployed relay currently exists.

## Versioned wire contract
Machine-readable schema: `xm-mt5-bridge.schema.json`.

The relay must accept exactly these message variants:
- `quote`: positive bid/ask, `ask >= bid`, broker tick time in milliseconds, and `source=XM_MT5`.
- `candle_batch`: 220–1000 completed OHLC bars for one supported timeframe, in strictly increasing chronological order.
- `candle`: one newly completed bar after the initial batch.

Required relay-side controls before any production connection:
1. Validate the bearer token in constant time, support rotation/revocation, and never log it.
2. Enforce TLS, request-size limits, per-token rate limits, and strict JSON schema validation.
3. Bind the token to one approved symbol and account/source label; reject symbol/source mismatches.
4. Reject crossed/invalid quotes, impossible OHLC geometry, duplicate/out-of-order bars, and timestamps too far in the future.
5. Compute quote age from broker `time_msc`; expose server receive time separately. A stale quote or missing timeframe must cause the Android app to show WAIT, never reuse a previous BUY/SELL.
6. Keep quote and candle provenance together so the app cannot mix this feed with another provider.
7. Return explicit machine-readable errors; do not silently accept partial history.

The schema is a contract, not a deployed API. The relay implementation, durable storage, endpoint URLs, secrets, TLS domain, and operational monitoring still need to be provisioned and tested. No credentials should be committed to this repository.

## Local receiver prototype (not production deployment)
A standard-library Python receiver now lives at `relay/receiver.py`. It stores the latest quote and candle history in SQLite and exposes these POST routes:
- `/v1/quote` — one quote message.
- `/v1/candles/batch` — initial 220–1000 completed bars.
- `/v1/candles` — one incremental completed bar.
- `/healthz` — process health only; it does not prove XM connectivity.

Run it only on loopback with `XM_RELAY_TOKEN` set to a long random secret, optionally set `XM_SYMBOL=XAUUSD`, `XM_RELAY_DB`, `XM_RELAY_BIND=127.0.0.1`, and `XM_RELAY_PORT=8765`. The process refuses non-loopback binds. A trusted reverse proxy must terminate TLS, overwrite `X-Forwarded-Proto: https`, apply request-rate limits, and forward only to loopback. Never expose this development server directly to the public internet.

The receiver rejects invalid symbols, crossed quotes, non-finite prices, invalid OHLC geometry, incomplete bars, future timestamps, unsorted batches, and stale/out-of-order incremental updates. It does not yet provide an authenticated Android read API, token rotation endpoint, deployment manifests, monitoring, or production hardening. Do not point the Android app or the MT5 EA at it until those pieces and end-to-end acceptance tests are complete.

Behavioral tests are in `tests/test_receiver.py`; static EA/schema checks remain in `tests/test_bridge_contract.py`.


## Authenticated read API for Android (prototype)
The receiver now exposes two read-only GET routes, separate from the MT5 publisher credential:
- `GET /v1/quote` — latest stored quote plus calculated age; returns HTTP 503 when the broker tick is older than 30 seconds.
- `GET /v1/candles?timeframe=M1&limit=400` — completed candles in chronological order; timeframe is one of M1/M5/M15/M30/H1/H4/D1 and limit is 1–1000.

Configure a distinct `XM_RELAY_READ_TOKEN` for the Android read client. Keep `XM_RELAY_TOKEN` exclusively for the MT5 publisher. Do not reuse the write token in the Android app. Both routes require HTTPS and bearer authentication; `/healthz` is process health only and is intentionally unauthenticated. The app must still validate source, quote age, timestamps, OHLC and all timeframes before it can display XM as its source. This read API has not been deployed or connected to Android yet.
