# GOLD AI NUCLEAR

Android XAU/USD reference-price monitor and conservative multi-timeframe analysis prototype.

The app does not connect to JustMarkets, does not receive broker bid/ask or spread, and never places orders.

## Free data path

- Primary quote: XAUS public /api/v1/spot?compact=1 endpoint; no API key or account required.
- Polling cadence: approximately 30 seconds, matching the provider's stated spot refresh cadence.
- Quote validation: data_state.status must be fresh, age must be at most 120 seconds, stale flag must not be true, and the provider quote timestamp must be recent and not in the future.
- Observations are stored locally in SQLite on the Android device.
- M1, M5, M15, M30, H1, H4 and D1 bars are aggregated from observed spot-price samples.

## Important sampling limitation

These locally aggregated bars are **sampled-price bars**, not complete exchange/broker OHLC candles. Their highs and lows contain only values observed at the polling times. They can miss moves between samples, and there is no historical spot-candle backfill in this no-key configuration.

XAUS also exposes a rolling intraday series sampled every five minutes; the app may seed its local observation store from those points, but it does not treat them as full OHLC bars. M1 history is collected locally after installation.

The app must show this limitation and must not describe the bars as JustMarkets candles. It does not synthesize missing observations or silently substitute COMEX futures.

## Signal guardrails

- The current prototype only considers a conservative M1/M5/M15 consensus.
- Each frame needs at least 35 completed sampled bars, at least two observations per bar, fresh quote data, and recent contiguous bars.
- The forming bar is excluded from signal calculation to avoid look-ahead/repainting.
- If any timeframe is incomplete, stale, weak or directionally conflicting, the result is WAIT.
- ATR-based entry/stop/target levels are indicative calculations from sampled prices, not broker-calibrated trading instructions.
- Pending orders, broker execution, a true 20-agent committee, economic-news integration, Android push notifications and a persistent trade-outcome journal are not yet implemented.

## Android build

The debug APK is built by .github/workflows/android-build.yml using GitHub Actions.

## Attribution

Market quote data is provided by XAUS (https://xaus.com/api/). Prices are indicative mid-market references, not tradable quotes. Follow the provider's freshness and fair-use guidance.
