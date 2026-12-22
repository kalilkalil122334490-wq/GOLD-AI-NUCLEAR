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

## 8. Indicator and market-structure library
The indicator catalog is modular and must expose values, parameters, timeframe, calculation timestamp and data-quality status. Indicator groups planned for the full product:

- Trend: SMA, EMA, WMA, HMA, MACD, ADX/DMI, Ichimoku, Parabolic SAR, Supertrend and moving-average ribbons.
- Momentum: RSI, Stochastic, Stochastic RSI, CCI, Williams %R, ROC and Momentum.
- Volatility: ATR, Bollinger Bands, Keltner Channels, Donchian Channels and historical/realized volatility.
- Volume/flow: tick-volume analysis, VWAP, OBV, MFI, Chaikin Money Flow and volume-profile levels where the feed supports the required data.
- Levels/structure: classic and Fibonacci pivots, Fibonacci retracements/extensions, confirmed swing structure, equal highs/lows, support/resistance and market sessions.
- Price action: candle formations and multi-candle patterns, with explicit confirmation rules and no look-ahead/repainting.

Implementation policy:
- An indicator is not considered implemented merely because it appears in the UI. It needs a tested calculation, parameter documentation, warm-up requirements and edge-case tests.
- Tick volume from MT5 must be labeled tick volume; do not misrepresent it as centralized exchange volume.
- Avoid stacking highly correlated indicators as if they were independent evidence.
- Signals require multi-timeframe context, spread/news/risk filters and out-of-sample validation. Indicator confluence alone is not proof of edge.

## 9. Development status update
The first indicator module currently implements SMA, Bollinger Bands, MACD, Stochastic, Williams %R, CCI, OBV, VWAP, Donchian Channels, ADX/DMI and classic pivots. Other listed indicators remain planned. A separate automated test file covers the implemented functions. The initial engine still has no verified live feed, production signal calibration, Android chart or push-notification delivery.

## 10. Trade memory and evidence-based learning
- Persist every emitted setup and its eventual outcome, including BUY, SELL, WATCH and WAIT decisions where applicable. Store the market snapshot at decision time: OHLC/tick-derived features, timeframe, spread, session, news context, indicator values/parameters, confirmed swing anchors, Fibonacci levels, entry/stop/targets, risk/reward, evidence, counter-evidence and engine version.
- Track trade lifecycle and outcome: triggered/not triggered, filled or paper-filled assumptions, exit reason, realized R multiple, maximum favorable/adverse excursion, fees/spread/slippage assumptions and timestamps. Distinguish a signal outcome from a real user's broker execution; never infer a fill that was not observed.
- Build a labeled historical pattern library from completed outcomes. Compare new setups with prior winners and losers using time-aware, normalized features and regime context. Show the closest analogues and which conditions match or differ.
- Winning examples may raise confidence only when a sufficiently large, relevant sample supports it. Losing examples may reduce confidence or block a setup only when repeated, statistically supported failure conditions are present. A single win or loss must never dictate a rule.
- Prevent leakage: use chronological train/validation/test splits, walk-forward evaluation and out-of-sample calibration. Do not use future candles, later news revisions or outcome-derived fields as inputs to a past decision.
- Use minimum sample sizes, uncertainty intervals, regime segmentation, drift monitoring and rollback/versioning. If evidence is sparse, contradictory or the market regime has changed, fall back to conservative WAIT rather than pretending the model has learned.
- Record why a setup was accepted, downgraded or rejected, and retain an auditable model/rule version so every recommendation can be explained and reproduced.
- User controls must allow review/export and deletion of journal data. Protect personal/account data; never commit it to the public repository.
- Learning initially informs recommendations and paper-trading only. It must not place broker orders automatically.

## 11. Fibonacci calculation and confluence rules
- Calculate retracements and extensions only from explicit, confirmed swing anchors; record anchor prices, timestamps, direction and timeframe.
- Support standard retracements 0, 23.6, 38.2, 50, 61.8, 78.6 and 100 percent, plus configurable extensions such as 127.2, 161.8 and 261.8 percent.
- Recompute levels when a new confirmed swing structure forms, while preserving the prior anchor/version for audit. Developing swings and provisional levels must be visibly distinguished from confirmed ones.
- Treat Fibonacci as contextual levels, not standalone buy/sell triggers. Require price-action confirmation and evaluate confluence with structure, support/resistance, volatility, trend, liquidity and risk.
- Test anchor selection, direction, zero-range swings, missing candles, timeframe boundaries and non-repainting behavior.


## 12. Dedicated live candlestick chart screen

The Android app must include a full-screen, dedicated XAUUSD live chart (not a static preview or a chart embedded only in the dashboard).

- Render real OHLC candlesticks from the verified MT5 market-data adapter. Update the active candle from incoming ticks and close it only at the timeframe boundary.
- Provide timeframe controls: M1, M5, M15, M30, H1 and H4. Show the selected timeframe, bid, ask, spread, data source, last-update time and connection state.
- Draw confirmed support and resistance as clearly labeled horizontal zones, not misleading single-pixel predictions. Show each level's timeframe, strength/evidence and whether price has tested or broken it.
- Draw confirmed trendlines and channels from confirmed swing points. Distinguish provisional/developing lines from confirmed lines and never silently repaint past annotations.
- Include optional overlays for EMA/SMA, Fibonacci retracements/extensions, swing highs/lows, chart patterns and liquidity/equal-high-low zones. Every overlay must be independently toggleable and have an explanation.
- Tapping a drawing opens its details: calculation method, anchor candles/prices, timeframe, creation/update time and invalidation condition. Allow users to hide/reset drawings without changing the underlying analysis.
- Support pinch zoom, drag/pan, crosshair with OHLC/time readout, auto-scroll to latest candle and a manual return-to-live control.
- Show explicit loading, no-data, stale-data, disconnected and market-closed states. Never draw fabricated candles or silently fall back to demo data.
- The chart must remain readable on small Android screens and support portrait and landscape layouts.
- Add automated tests for candle aggregation/update, timeframe boundaries, drawing anchors, support/resistance zones, trendline confirmation, reconnect/gap handling and stale-feed display.


## 13. Signal issue time, local timezone and expiry countdown

Every BUY, SELL or WATCH recommendation must display:
- Exact signal issue date and time in the user's configured local timezone; default to Europe/Istanbul (Türkiye), with the timezone label visible.
- Hours and minutes clearly, plus seconds where useful for audit logs. Store the canonical event timestamp in UTC and render it locally.
- The timeframe and expected validity duration in minutes, based on the strategy and timeframe. This duration is an estimate, not a guarantee or a promise that price will reach a target.
- A live countdown to the estimated expiry time, calculated from the signal's absolute expiry timestamp. The countdown must not reset on app refresh or device restart.
- At expiry, visibly mark the signal EXPIRED and re-evaluate it using fresh market data; never continue showing an expired setup as active.
- If market data is stale, the device clock is unreliable, or the expiry cannot be calculated safely, show the limitation and do not display a misleading countdown.
- If the setup is invalidated before expiry (for example, price crosses its invalidation level), immediately mark it INVALIDATED and stop presenting it as active.
- Keep the issue time, expiry time, timezone, validity estimate, invalidation time and status transition in the audit/journal record.
