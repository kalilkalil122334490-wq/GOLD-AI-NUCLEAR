# GOLD AI NUCLEAR — Approved Feature Expansion

This document records the user's approved additions for the XM/MT5-targeted XAUUSD Android project. It is a delivery specification, not a claim that these features are already implemented.

## Product baseline and compatibility
- Preserve the latest user-confirmed successful Android UI as the visual/product baseline; do not restart from an older app or merge the Bitcoin app.
- Project: GOLD AI NUCLEAR, instrument XAUUSD, target broker XM and platform MT5.
- Keep the Arabic Android-first interface, live candlestick chart, M1/M5/M15/M30/H1/H4/D1 timeframe controls, recommendation screen, and risk section.
- Current available market data is Biquote indicative MT5-derived data. It is NOT an authenticated XM account feed, not an XM execution quote, and not an order-routing connection. Clearly label this until an authorized XM integration is implemented and verified.
- Keep the user's YouTube reference (video ID yDm2NNJE4Pk) in the project requirements. Its content has not yet been reviewed; do not claim video-derived implementation until a transcript or accessible video is analyzed.

## Approved feature additions

### P0 — Data integrity and broker alignment
1. Repair and verify live quote streaming/reconnect behavior; retain a clearly labelled polling fallback.
2. Use one validated quote source for the displayed price and chart; show source, timestamp, quote age, bid, ask and spread.
3. Add explicit XM-vs-reference-feed comparison only when genuine XM quote data is available. Never label third-party prices as XM prices.
4. Enforce freshness, OHLC validity, completed-candle and continuity checks for every timeframe used in a decision. Missing/stale data means WAIT.
5. Add feed-health diagnostics and visible last-update time.

### P1 — Quantitative and geometric analysis
6. Quantitative engine: EMA, RSI, MACD, ADX, ATR, Bollinger Bands, Stochastic, Williams %R and CCI, with calculations from completed candles and unit-tested formulas.
7. Volatility/regime classification: trend, range, expansion, contraction and abnormal volatility.
8. Multi-timeframe agreement across M1, M5, M15, M30, H1, H4 and D1; explain each timeframe's vote and conflicts.
9. Geometric/price-structure engine: confirmed swing pivots, trendlines, channels, triangles, wedges, head-and-shoulders and consolidation zones. Patterns must include confirmation/invalidation conditions; avoid look-ahead bias.
10. Fibonacci retracements/extensions anchored to confirmed swing points.
11. Liquidity and supply/demand radar: equal highs/lows, sweep candidates, displacement, imbalance/FVG and false-breakout candidates. Treat these as price-derived proxies, not actual order-book liquidity unless a genuine depth feed exists.
12. Scenario radar: bullish/bearish/neutral paths with trigger, entry zone, invalidation, targets, horizon and confidence calibration. No unsupported directional prediction when evidence is incomplete.

### P2 — Risk and trade planning
13. Risk engine: position size based on user-entered account equity, risk percentage, stop distance and verified XM contract/tick specifications. Disable lot-size output until contract specs are confirmed; never assume leverage or contract size.
14. ATR/structure-aware stop loss, TP1/TP2/TP3, risk/reward, trailing-stop suggestions and break-even logic.
15. Separate scalp, intraday, swing and multi-day scenario horizons.
16. Pending-order plans (Buy Limit, Sell Limit, Buy Stop, Sell Stop) with trigger, expiry and invalidation; informational only until authorized order execution is explicitly implemented.
17. Add a hard rule: no BUY/SELL card without entry, stop, targets, expiry, source timestamp and reason. Otherwise WAIT.

### P3 — News, learning and validation
18. Economic calendar with event time in Europe/Istanbul, impact tier, affected currencies, pre-event caution window and source attribution. Prefer authoritative calendars; RSS headlines alone are not a complete calendar.
19. Signal journal recording issue time, source snapshot, inputs, direction, levels, expiry, outcome and reason for closure.
20. Outcome analytics: win rate, expectancy, profit factor, drawdown and performance by timeframe/regime. Do not optimize solely to historical win rate.
21. Historical backtesting with spread/slippage assumptions, out-of-sample and walk-forward tests, and protection against look-ahead/survivorship bias.
22. Android notifications for new signal, invalidation, target hits and expiry, with permission-aware behavior.
23. Calibrate confidence against forward outcomes; do not present heuristic scores as statistically proven probabilities until calibrated.

## Release gates
- Build and unit tests pass.
- Emulator install/launch smoke test passes.
- Live feed connection and validated tick receipt pass with diagnostics; if provider streaming is unavailable, the app must clearly report fallback/stale state and remain conservative.
- Verify all seven timeframe data paths and no synthetic candles being mistaken for provider OHLC.
- Verify WAIT behavior for stale/missing/conflicting data.
- Verify entry/stop/targets, expiry, notifications and journal behavior with deterministic tests.
- Verify on the user's Android phone before calling the APK a tested release.
- No real XM login or trading credentials are requested in this project unless a documented, secure, broker-authorized integration is available. No order execution without explicit separate authorization.

## Video reference
- YouTube: https://youtube.com/watch?v=yDm2NNJE4Pk
- Status: reference received; content not yet accessible/reviewed. Analyze its transcript or user-provided video before attributing any feature to it.
