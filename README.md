# GOLD AI NUCLEAR

Android XAUUSD monitor and conservative multi-timeframe analysis prototype.

## Free market-data path

- Primary provider: Biquote public REST API (no API key or signup documented).
- Quote: `GET https://biquote.io/api/XAUUSD?allowStale=false`.
- Candles: `GET /api/XAUUSD/ohlc` with intervals M1, M5, M15, M30, H1, H4 and D1.
- The displayed mid quote and chart OHLC are sourced from the same provider to avoid mixing XAUS spot quotes with unrelated chart candles.
- Quote freshness, market state, timestamp, bid/ask and spread are validated before displaying a live price.
- OHLC bars are provider-supplied candles, not synthetic candles generated from 30-second spot snapshots.
- The feed is MT5-derived and indicative; it is NOT a JustMarkets account feed, does not provide a JustMarkets execution price, and cannot place orders.

## Signal guardrails

- Signal consensus uses M1, M5 and M15.
- Each timeframe requires at least 35 completed consecutive candles with no missing intervals.
- The newest potentially-forming candle is excluded from signal calculation.
- Full provider OHLC bars are validated by their OHLC structure; they are not assigned fake sample counts.
- If any frame is incomplete, stale, invalid or directionally conflicting, the result is WAIT.
- ATR-based entry, stop and target levels are indicative calculations, not broker-calibrated trading instructions.

## Not implemented yet

Pending-order lifecycle and expiry tracking, actual trade execution, a true 20-agent independent analyst committee, a verified economic-news alert pipeline, Android external notifications, and a persistent trade-outcome journal are not yet implemented. The app must not imply otherwise.

## Android build

The debug APK is built by `.github/workflows/android-build.yml` using GitHub Actions.

## Data attribution and caveats

Market data is provided by Biquote (https://biquote.io/). Its published documentation describes public no-key REST access, MT5-derived quotes, and OHLC intervals from 1 minute to 1 day (https://biquote.io/docs/). Data is indicative and may differ from JustMarkets. Verify prices and spread in the broker terminal before making any trading decision.
