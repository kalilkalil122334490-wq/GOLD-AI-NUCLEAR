# GOLD AI NUCLEAR

Android XAUUSD monitoring and conservative multi-timeframe analysis prototype.

## Market data and broker boundary

- The app currently reads indicative XAUUSD data from the public Biquote API; it does not authenticate to an XM account or read an XM/MT5 terminal session.
- Quote endpoint: `GET https://biquote.io/api/XAUUSD?allowStale=false`.
- Candle endpoint: `GET /api/XAUUSD/ohlc` with M1, M5, M15, M30, H1, H4 and D1 intervals.
- The displayed quote and chart candles use the same provider to avoid mixing unrelated price feeds.
- The provider describes its feed as MT5-derived. It is indicative market data, not a verified XM bid/ask execution quote. Prices, spreads and fills can differ from XM.
- The app does not place, modify or close broker orders.

## Signal and chart behavior

- The app supports M1, M5, M15, M30, H1, H4 and D1 chart intervals.
- The signal engine checks multi-timeframe candle completeness, freshness and directional agreement; WAIT is the safe result when required evidence is missing or conflicting.
- The newest potentially forming candle is excluded from completed-candle signal calculations.
- Entry, stop and target prices are analytical estimates, not broker-calibrated execution instructions.
- The on-device analyst panel aggregates 10 technical analysis domains and 100 weighted rule votes. These are not 100 independent AI agents or services.

## Pending-order scenarios and trade journal

- BUY LIMIT, SELL LIMIT, BUY STOP and SELL STOP scenarios are calculated and tracked locally with their trigger, stop, invalidation, six target levels and expiry.
- Pending scenarios are shadow/educational plans only. They are not transmitted to XM/MT5 and do not create real broker orders.
- The app keeps local signal/outcome state for lifecycle checks. Historical replay and local state are not a verified live broker trade history.

## Notifications and monitoring limits

- Android notifications are implemented for signal/lifecycle events when the user grants notification permission.
- Background safety-net checks use Android WorkManager. Periodic WorkManager execution has a 15-minute minimum interval and is subject to Android battery and scheduling policies; it is not continuous tick-by-tick monitoring.
- The foreground live feed and background notification worker are separate paths. A successful emulator smoke test verifies app launch and receipt of validated feed ticks in the test environment, not uninterrupted delivery on every physical device.

## Not yet verified / not implemented

- Direct authenticated XM/MT5 account integration and broker order execution.
- Continuous push alerts independent of Android background scheduling.
- A verified economic-calendar/news-alert pipeline.
- A genuinely independent multi-agent AI committee.
- Real-money forward testing, broker-specific contract/tick-value calibration, and proof of live trading profitability.

## Build and test

The Android debug APK is built by `.github/workflows/android-build.yml`. CI runs Android unit tests, validates the APK package, installs and launches it in an Android emulator, and checks for validated XAUUSD feed ticks and process crashes.

## Data attribution and risk

Market data is provided by Biquote (https://biquote.io/). Consult its documentation at https://biquote.io/docs/. Verify the live quote, spread, contract specifications and execution price in the XM terminal before making any trading decision. This prototype is not financial advice and must not be treated as an automated trading system.
