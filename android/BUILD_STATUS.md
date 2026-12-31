# GOLD AI NUCLEAR — Android integration status

This is an actively developed Android client. A successful CI build does not prove live-market correctness or physical-device compatibility.

## Implemented in source
- Native Android app branded GOLD AI NUCLEAR, with Arabic chart and recommendations screens.
- One Biquote XAUUSD indicative MT5-derived feed supplies both the displayed header quote and native candlestick chart data. This is not a direct XM account feed or executable broker quote.
- M1, M5, M15, M30, H1, H4, and D1 OHLC are requested concurrently and cached. The provider response count is used as returned; no artificial candle count is shown.
- Native candlestick chart with zoom controls, support/resistance, swing trendlines, Fibonacci retracement, and basic candle-pattern labels.
- Conservative signal engine requires a fresh quote and 35 completed consecutive candles on M1, M5, and M15; at least two valid short frames must agree. A technical candidate remains WAIT until at least 50 comparable completed outcomes exist and the 95% Wilson lower bound is at least 80%; candidate outcomes are shadow-tracked locally while calibration warms up.
- The 100-rule specialist council reviews all seven timeframes (M1 through D1), with up to 400 completed candles per timeframe, as additional context. It does not independently gate direct BUY/SELL: the signal engine requires at least two agreeing valid short frames (M1/M5/M15), a fresh valid Bid/Ask quote, and the historical probability gate. These are deterministic rule-based reviewers, not 100 independent AI models or human analysts.
- BUY/SELL levels, 15-minute expiry countdown, Turkey local timestamps, Android notification channel and runtime notification permission request.
- Persistent signal history and outcome journal; signal state is protected from casual reversal and tracks invalidation/expiry.
- Free RSS headline collection from Kitco, Federal Reserve, and BLS. News bias is a cautious keyword-based filter, not a full economic calendar or deep article analysis.
- Gold session radar estimates Tokyo, London and New York session openings using their daylight-saving-aware time zones, displays Istanbul-local times and a live countdown, and shows a rolling multi-day weekday schedule. Session windows are estimates only. The radar also compares the latest completed M1 candle range with the prior 20-candle average to flag unusual price expansion; this is a price-activity proxy, not traded volume or proof of actual liquidity entry. The current quote feed does not expose verified exchange-wide volume or order-book depth.

## Not yet verified / incomplete
- Direct XM market-data integration: not present. Biquote remains an indicative third-party feed and may differ from the user's broker quote.
- The M30/H1/H4/D1 council currently evaluates up to 400 valid returned OHLC candles, but does not apply the same strict 35-bar continuity gate used by the three short-term signal-engine frames.
- Full institutional economic calendar and robust event-impact scoring: not implemented.
- Physical-device installation and end-to-end verification on the user's Tecno Android phone: not performed.
- Signal accuracy and broker execution levels: not validated; signals are analytical guidance only, not broker orders.

## Release gate
Do not call the app finished or provide an APK as a verified release until the latest Android build, emulator launch smoke test, artifact upload, and physical-device checks are complete. Keep the app in WAIT whenever quote freshness, required short-term candle continuity, short-frame agreement, or the historical probability gate is not met.
- Automatic XAUUSD trade-calculation engine added in `AutomaticTradeCalculator.java`: validates supplied contract specifications, calculates risk-based lot size rounded down to lot step, stop-loss cash risk, TP1–TP6 P/L and reward/risk, spread cost, total risk including spread, and estimated margin. It intentionally returns unavailable when verified XM contract/tick/margin/account-currency conversion inputs are missing or invalid; it does not guess broker specifications.
- Calculator engine and dedicated Arabic calculator tab are present in source. The tab collects BUY/SELL, equity, risk, entry, stop, TP1–TP6 and spread, but correctly refuses monetary/lot outputs until XM contract, tick, margin and account-currency conversion data are verified.
- Added a dedicated Arabic `الحاسبة الذكية` tab in `MainActivity` with BUY/SELL selection and editable equity, risk %, entry, stop, TP1–TP6 and spread fields. The screen invokes `AutomaticTradeCalculator`, but currently deliberately reports unavailable because verified XM contract/tick/margin specifications and account-currency conversion are not configured. This prevents fabricated lot sizes or monetary P/L.
- UI wiring is included in the previously tested source branch. Android Debug APK workflow run #371 passed build, unit tests, APK checks and emulator smoke test on commit `81df7e33e3279b8b1618e0d427ad7f72ae5e5b0d`. Physical-device verification and live broker integration remain outstanding.

## Latest build verification
- Android Debug APK workflow run #371 for commit `81df7e33e3279b8b1618e0d427ad7f72ae5e5b0d` passed build, Android unit tests, APK package checks and emulator smoke test. This does not establish direct XM quote accuracy, broker execution, or physical-device compatibility.
- Pending-order unresolved-outcome accounting and the gold liquidity session radar (including the M1 range-expansion proxy) were validated by Android Debug APK workflow run #373 for commit `6a99a03870b4ff461da0b5054004694ec88948fd`: build, Android unit tests, APK package verification, and emulator smoke checks all passed. The APK artifact was uploaded. The smoke-test log confirms validated XAUUSD REST/SignalR ticks, screenshot capture, UI hierarchy capture, and `ALL_EMULATOR_CHECKS=PASS`. The separate diagnostics-artifact upload step warned that `.ci-diagnostics/` was not found, so the screenshot/log bundle itself was not retained as a downloadable artifact. This is CI/emulator verification only, not XM broker-feed verification or physical-phone verification.

## Approved feature backlog (not to be represented as completed)
- Deeper liquidity/sweep and false-breakout analysis, imbalance/FVG and supply/demand zones based on available OHLC only (not order-book claims).
- Calibrated probability/scenario engine, multi-timeframe invalidation and confidence tracking.
- Economic calendar with Europe/Istanbul event times and impact filtering.
- Trade outcome memory, deduplication, TP1-TP3, break-even and trailing-stop guidance.
- Backtesting with spread/slippage, out-of-sample and walk-forward safeguards.
- XM quote/specification verification and source-vs-broker discrepancy warnings; no account login or order execution without a documented safe integration.
- Pending-order plans for BUY LIMIT, SELL LIMIT, BUY STOP and SELL STOP are locally simulated information only; they do not place or modify broker orders. Replay outcomes distinguish WIN, LOSS, AMBIGUOUS, NO_TRIGGER and INSUFFICIENT; INSUFFICIENT is excluded from the resolved win-rate denominator and displayed separately. Android notifications and automatic risk/lot calculator remain subject to end-to-end and verified XM contract-data checks.
