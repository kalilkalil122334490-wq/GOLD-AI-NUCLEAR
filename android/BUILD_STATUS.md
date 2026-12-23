# GOLD AI NUCLEAR — Android integration status

This is an actively developed Android client. A successful build is not proof of live-market correctness or physical-device compatibility.

## Implemented in source
- Native Android app branded GOLD AI NUCLEAR, with Arabic chart and recommendations screens.
- One Biquote XAUUSD indicative MT5-derived feed supplies both the displayed header quote and the native candlestick chart data; this is not a direct JustMarkets account feed or executable broker price.
- Timeframe selector supports M1, M5, M15, M30, H1, H4, and D1. The provider adapter requests up to 1,000 OHLC bars per requested timeframe, subject to provider response limits.
- Native candlestick chart with zoom controls, support/resistance, swing trendlines, Fibonacci retracement, and basic candle-pattern labels.
- Conservative signal engine requires 35 completed, consecutive candles on M1, M5, and M15, a fresh quote, and directional agreement. The other chart timeframes are viewable but are not yet part of the signal consensus.
- Specialist council has 100 deterministic algorithmic reviewers across 10 technical domains. These are transparent rule-based reviewers, not 100 independent AI models or human analysts. The council examines up to 400 recent completed candles per input timeframe.
- BUY/SELL signal levels, 15-minute expiry countdown, Turkey local timestamps, Android notification channel and permission request.
- Persistent signal history and outcome journal; signal state is protected from casual reversal and tracks invalidation/expiry.
- Free RSS headline collection from Kitco, Federal Reserve, and BLS; current news bias is a cautious keyword-based filter, not a full economic-calendar or deep news-analysis integration.
- CI workflow compiles the debug APK, checks package contents, installs it on an Android emulator, launches it, and uploads the APK artifact after the smoke test passes.

## Not yet verified / incomplete
- Direct JustMarkets market-data integration: not present. Biquote remains an indicative third-party feed and may differ from the user's broker quote.
- Full seven-timeframe signal consensus (M1 through D1): not implemented; signal decision currently uses M1, M5, and M15.
- Full institutional economic calendar, reliable event-impact scoring, and deep article analysis: not implemented.
- Physical-device installation and end-to-end verification on the user's Tecno Android phone: not performed.
- Signal accuracy and broker execution levels: not validated; signals are analytical guidance only, not broker orders.

## Release gate
Do not call the app finished or provide an APK as a verified release until the latest Android build, emulator launch smoke test, artifact upload, and physical-device checks are complete. Keep the app in WAIT whenever quote freshness or candle continuity requirements are not met.
