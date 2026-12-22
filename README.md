# GOLD AI NUCLEAR

Android-focused XAUUSD market research and decision-support application.

The app does not connect to a brokerage account and does not place orders. It is intended to display a live reference chart and, once a verified candle feed is integrated, produce evidence-based BUY / SELL / WAIT analysis.

## Current Android implementation

- Native Android launcher application.
- Internet permission for the embedded chart.
- TradingView chart embedded in a WebView using the OANDA:XAUUSD reference symbol.
- Chart timezone set to Europe/Istanbul.
- Chart timeframe selector is provided by the embedded chart, including 1m, 5m, 15m, 30m, 1h, 4h and 1D where supported by the data provider.
- WebView error handling and Activity lifecycle cleanup.
- Clear WAIT state while the analysis engine has no verified live OHLC feed.

The embedded chart is a visual reference only. It is not yet connected to the Python analysis engine. Its quote may differ from JustMarkets. Do not interpret the chart as a broker quote or a trade recommendation.

## Analysis engine

`engine/` contains deterministic XAUUSD analysis code that accepts timestamped OHLC candles supplied by a caller. It does not fetch market data, connect to a broker, or execute trades.

The engine must only receive validated candles with source and timestamps. Incomplete, stale, out-of-order or conflicting data must result in WAIT.

## Planned work — not yet verified as implemented

- Verified live OHLC provider for M1, M5, M15, M30, H1, H4 and D1.
- Source and timestamp validation plus stale-feed protection.
- Shared quote source between chart and signal engine, or explicit source mismatch guard.
- Multi-timeframe indicators, support/resistance, trendlines, Fibonacci and market-structure analysis.
- BUY NOW / SELL NOW and pending entry ideas with invalidation, stop and targets.
- Turkey-local signal timestamps and estimated expiry countdown.
- Local trade journal, outcome evaluation and Android notifications.
- Economic calendar context where reliable data is available.

## Build

The Android debug APK is built by the GitHub Actions workflow in `.github/workflows/android-build.yml`.

## Safety and data integrity

- No hard-coded API keys, broker passwords or tokens.
- No sample candles or fabricated live prices.
- Every market-data record must carry a source and timestamp.
- No signal is guaranteed; WAIT is the correct result when evidence is insufficient.
- No automatic brokerage execution.
