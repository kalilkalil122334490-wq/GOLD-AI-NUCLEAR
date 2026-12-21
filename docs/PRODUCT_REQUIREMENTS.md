# GOLD AI NUCLEAR — Product requirements

## Core promise
A gold-specific, evidence-driven XAUUSD market intelligence app for Android, designed around verified XM / MetaTrader 5 market data. The app is a decision-support tool; it must never promise profits or invent live prices, candles, news, or signals.

## 1. Real external phone alerts
- Android push/local notifications must be delivered when the app is backgrounded or closed, subject to Android permissions, battery restrictions and a running/available backend.
- Use a persistent backend market monitor plus push delivery (FCM) for reliable remote alerts; WorkManager is for resilient periodic work, not tick-by-tick streaming.
- Notification content: instrument, timeframe, BUY/SELL/WATCH, confidence/evidence summary, entry zone, invalidation/stop, targets, event timestamp and deep link to the chart.
- User controls: enable/disable, sound/vibration, quiet hours, minimum confidence, event types and duplicate cooldown.
- Never notify on stale data or unconfirmed/incomplete setups. Deduplicate alerts by setup ID and state transition.

## 2. Real live candlestick chart
- Render actual OHLC candles from a verified XM MT5 feed/bridge, not simulated or cosmetically animated candles.
- Support M1, M5, M15, M30, H1, H4 and live bid/ask/spread display.
- Update the current candle from incoming ticks; finalize it only at timeframe close. Show source, last update and connection/staleness status.
- Handle reconnects, gaps, out-of-order ticks, server time and market closures. Never silently substitute demo data.

## 3. Smart chart drawing
- Confirmed swing highs/lows, support/resistance zones, trendlines and channels.
- Fibonacci retracements/extensions anchored to confirmed swings.
- Detect and annotate patterns only after their confirmation rules are met; label developing patterns as provisional.
- Liquidity pools, equal highs/lows, sweeps and false breakouts with clear evidence and invalidation.
- Every overlay must be toggleable and explain its calculation; avoid repainting historical signals.

## 4. Proactive market intelligence
- Monitor volatility, trend regime, momentum, spread, session and multi-timeframe alignment.
- Detect approaching levels and setup formation early, but label it WATCH / developing, never a confirmed trade.
- Scenario engine: bullish, bearish and neutral paths with trigger, invalidation and evidence; update as new data arrives.
- Economic calendar/news with source, publication time, currency/impact and freshness. Suppress or downgrade signals around high-impact events according to configurable rules.
- No claims of certain prediction or guaranteed accuracy.

## 5. Evidence-based trade recommendations
- BUY / SELL / WAIT only; WAIT is mandatory when evidence conflicts, feed is stale, spread is abnormal or risk is elevated.
- Each recommendation includes timeframe, entry/entry zone, stop-loss, targets 1–3, risk/reward, confidence score, supporting evidence, opposing evidence, invalidation and expiry.
- Confidence must be calibrated from historical out-of-sample results; do not call an arbitrary weighted score a probability.
- No broker order execution in initial releases. Paper-trade and journal every emitted signal to evaluate performance.

## 6. Risk and user settings
- XM / MT5 symbol and contract specifications must be fetched/verified; account currency, balance, leverage, tick size/value, lot step, minimum lot and stop rules are user/broker-specific.
- Position sizing must calculate from chosen risk amount and actual stop distance; reject trades below broker minimum if they exceed risk limits.
- Include spread, slippage and commission assumptions in backtests and risk estimates.

## 7. Engineering and release gates
- Keep engine, market-data adapter, API/backend, Android client and notification service separate.
- Secrets only in server environment / Android secure storage; never commit credentials or tokens.
- Automated unit/integration tests, historical walk-forward evaluation, replay tests, reconnect tests and Android notification permission tests.
- Release APK only after CI succeeds, APK installs, live feed provenance is verified, and notifications are tested on a physical Android device.
- Explicitly label unimplemented features; no mock interface may be presented as a working live feature.

## Current implementation status
The repository currently contains an initial deterministic Python indicator/signal core and unit tests. Live MT5 streaming, Android chart, push notifications, news integration, smart drawing and production-grade signal validation remain planned, not yet implemented.
