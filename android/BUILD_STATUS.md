# Android integration status

The initial native Android scaffold has been extended on the
`biquote-xauusd-integration` branch.

## Added in this branch
- Public Biquote XAUUSD REST quote client (no API key).
- Bid, ask, midpoint, quote timestamp and upstream feed source display.
- Native candlestick chart view.
- Timeframe selector for M1, M5, M15, M30, H1, H4 and D1.
- Quote refresh polling and OHLC refresh polling.
- Explicit indicative-feed disclosure; this is not a verified JustMarkets execution quote.
- Python provider adapter, seven-timeframe mapping, mocked unit tests and a live-feed smoke-check workflow.

## Not yet verified or complete
- Live quote/OHLC endpoint smoke check has not yet passed end-to-end.
- Android build for this branch and installation on a physical phone are not yet confirmed.
- SignalR/WebSocket streaming is not yet wired into the Android UI; the current UI polls REST.
- Production multi-timeframe recommendation engine is not yet connected to the Android screen.
- Support/resistance overlays, trendlines, Fibonacci drawings and pattern labels are not yet rendered in the Android chart.
- News/calendar and Android notifications are not yet implemented.
- No JustMarkets account execution or broker authentication is connected.

Do not treat this branch as a finished trading application or use it as an execution signal source.
