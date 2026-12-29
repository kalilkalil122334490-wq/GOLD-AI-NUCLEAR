# GOLD AI NUCLEAR — Android integration status

This is an actively developed Android client. A successful CI build does not prove live-market correctness or physical-device compatibility.

## Implemented in source
- Native Android app branded GOLD AI NUCLEAR, with Arabic chart and recommendations screens.
- One Biquote XAUUSD indicative MT5-derived feed supplies both the displayed header quote and native candlestick chart data. This is not a direct JustMarkets account feed or executable broker quote.
- M1, M5, M15, M30, H1, H4, and D1 OHLC are requested concurrently and cached. The provider response count is used as returned; no artificial candle count is shown.
- Native candlestick chart with zoom controls, support/resistance, swing trendlines, Fibonacci retracement, and basic candle-pattern labels.
- Conservative signal engine requires a fresh quote and 35 completed consecutive candles on M1, M5, and M15.
- The 100-member specialist council now reviews all seven timeframes (M1 through D1), with up to 400 completed candles per timeframe. BUY/SELL requires 65/100 votes, at least 7/10 specialist domains, and agreement from all seven timeframe vote groups. These are deterministic rule-based reviewers, not 100 independent AI models or human analysts.
- BUY/SELL levels, 15-minute expiry countdown, Turkey local timestamps, Android notification channel and runtime notification permission request.
- Persistent signal history and outcome journal; signal state is protected from casual reversal and tracks invalidation/expiry.
- Free RSS headline collection from Kitco, Federal Reserve, and BLS. News bias is a cautious keyword-based filter, not a full economic calendar or deep article analysis.

## Not yet verified / incomplete
- Direct JustMarkets market-data integration: not present. Biquote remains an indicative third-party feed and may differ from the user's broker quote.
- The M30/H1/H4/D1 council currently evaluates up to 400 valid returned OHLC candles, but does not apply the same strict 35-bar continuity gate used by the three short-term signal-engine frames.
- Full institutional economic calendar and robust event-impact scoring: not implemented.
- Physical-device installation and end-to-end verification on the user's Tecno Android phone: not performed.
- Signal accuracy and broker execution levels: not validated; signals are analytical guidance only, not broker orders.

## Release gate
Do not call the app finished or provide an APK as a verified release until the latest Android build, emulator launch smoke test, artifact upload, and physical-device checks are complete. Keep the app in WAIT whenever quote freshness, required short-term candle continuity, or seven-frame council agreement requirements are not met.
- Automatic XAUUSD trade-calculation engine added in `AutomaticTradeCalculator.java`: validates supplied contract specifications, calculates risk-based lot size rounded down to lot step, stop-loss cash risk, TP1/TP2/TP3 P/L, reward/risk, spread cost and estimated margin. It intentionally returns unavailable when XM contract/tick/margin/account-currency conversion inputs are missing or invalid; it does not guess broker specifications.
- Calculator engine is currently a source-level component only. It has not yet been connected to a visible calculator screen or signal cards, and no Android build/unit-test/emulator run has yet verified this addition.
- Added a dedicated Arabic `الحاسبة الذكية` tab in `MainActivity` with BUY/SELL selection and editable equity, risk %, entry, stop, TP1/TP2/TP3 and spread fields. The screen invokes `AutomaticTradeCalculator`, but currently deliberately reports unavailable because verified XM contract/tick/margin specifications and account-currency conversion are not configured. This prevents fabricated lot sizes or monetary P/L.
- UI wiring is source-committed but not yet build-verified. No workflow run was returned for the UI commit; compilation, unit tests, emulator launch, and on-device verification remain required before APK delivery.
