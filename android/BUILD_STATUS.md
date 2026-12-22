# Android build and integration status

This is an early native Android client, not a finished trading application.

Implemented:
- Native Android launch screen branded GOLD AI NUCLEAR.
- Embedded TradingView XAUUSD reference chart using OANDA as the displayed chart symbol/source.
- Android-side Yahoo Finance XAUUSD=X indicative quote/OHLC adapter with timeframe selection, candle validation, stale-data checks and 60-second refresh.
- Header quote and feed status display the Yahoo source and candle count.
- Internet permission and WebView lifecycle/error handling.
- No fabricated prices, candles, or trade recommendations.
- CI workflow that compiles and uploads a debug APK artifact.
- Python engine validation now recognizes M1, M5, M15, M30, H1, H4, and D1 candle intervals.

Not implemented or device-verified:
- A single verified provider feed unified with the displayed chart and connected to the Android analysis engine. The current Yahoo feed is indicative and separate from the OANDA TradingView embed.
- A unified quote/candle source for the header, chart, and signal calculations.
- Live BUY/SELL and pending-order generation in the Android client.
- Android signal notifications, economic calendar, and persistent signal history.
- Installation and end-to-end testing on a physical Android phone.

The embedded chart is a visual reference only. The app must remain in WAIT until verified market data is connected to the analysis engine. A successful CI build does not prove runtime behavior or trading-signal correctness.
