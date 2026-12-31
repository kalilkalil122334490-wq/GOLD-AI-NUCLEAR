# Japanese Candlestick Expert Analyzer — GOLD AI NUCLEAR

## Purpose
Add an explainable Japanese-candlestick analysis module to the existing GOLD AI NUCLEAR app. It must analyze every completed candle and meaningful multi-candle sequence on available timeframes, explain the evidence in Arabic, and feed the existing signal-quality gate. It must not issue a trade from a candlestick name alone.

## Candle-by-candle inspection
For every completed OHLC candle, calculate and retain:
- Open, high, low, close, absolute body, upper/lower wick, total range, body/range ratio, wick/body ratios, close location within range, bullish/bearish/neutral direction, and gap where meaningful.
- Relative body/range versus recent ATR and rolling candle statistics.
- Whether the candle is complete, timestamp-valid, fresh, and part of a continuous series.
- Location relative to detected support/resistance, supply/demand, trendline, Fibonacci confluence, recent swing points, and consolidation boundaries.
- Volume only if a trustworthy volume field is actually available. Do not infer traded volume from tick count or candle range.

## Pattern library to detect
### Single-candle patterns
- Doji and variants: standard, long-legged, dragonfly, gravestone.
- Hammer, hanging man, inverted hammer, shooting star.
- Bullish/bearish marubozu and long-body candles.
- Spinning top, high-wave candle, small-body indecision.
- Pin bars and rejection candles with configurable wick/body and close-location thresholds.

### Two-candle patterns
- Bullish/bearish engulfing.
- Piercing line and dark cloud cover.
- Bullish/bearish harami and harami cross.
- Tweezer top and tweezer bottom.
- Matching/high-price/low-price doji and kickers where data supports robust identification.
- Inside bar, outside bar, bullish/bearish counterattack and separating-line structures.

### Three-candle and multi-candle structures
- Morning star and evening star; doji variants.
- Three white soldiers and three black crows.
- Three inside up/down and three outside up/down.
- Rising/falling three methods.
- Abandoned baby only when gap conditions are genuinely observable.
- Three-bar reversal, island/gap patterns only when market data genuinely contains gaps.
- Inside-bar breakouts, compression/expansion, consecutive trend candles, exhaustion and failed-breakout sequences.

Pattern definitions must be explicit, parameterized, tested, and adapted carefully to the near-continuous XAUUSD market where classic exchange gaps may be rare. Avoid labeling approximate structures as exact textbook patterns.

## Contextual expert interpretation
For each detected pattern, provide:
1. Arabic pattern name and English canonical name.
2. Candle index/time and timeframe; whether the pattern is confirmed by a completed candle.
3. Bullish, bearish, or neutral implication.
4. Strength grade (e.g. weak/moderate/strong) based on explicit evidence, not a fabricated success percentage.
5. Exact evidence: body/wick ratios, close position, range/ATR, prior trend, level interaction, and confirmation.
6. Context: support/resistance proximity, trend regime, higher-timeframe structure, momentum and volatility state.
7. What would confirm it, what invalidates it, and the next price levels to monitor.
8. Historical pattern outcome only when backed by a sufficient, out-of-sample sample; show sample size and confidence interval. Otherwise label historical probability unavailable.

## Multi-timeframe analysis
Analyze completed candles separately on M1, M5, M15, M30, H1, H4 and D1 when data is available. Show agreement/disagreement and never silently substitute one timeframe for another. Do not allow an incomplete or stale timeframe to contribute a confirmed pattern.

## Signal integration
- Candlestick patterns are evidence inputs to the support/resistance signal engine, not standalone buy/sell instructions.
- Support + confirmed bullish rejection + aligned context may contribute to BUY eligibility.
- Resistance + confirmed bearish rejection + aligned context may contribute to SELL eligibility.
- A confirmed close beyond a level may indicate breakout/continuation, not a reversal.
- Contradictory, low-quality, unconfirmed, stale, or ambiguous conditions => WAIT.
- A pattern that appears mid-candle is provisional only; promote it to confirmed only after candle close.
- Require spread-aware entry, SL and TP1–TP6 validation, risk/reward checks, expiry and invalidation.
- Maintain separation between analytical direct signals and locally simulated pending plans. Do not claim broker order placement without verified XM execution integration.

## UI requirements
Add a dedicated Arabic panel/tab named "خبير الشموع اليابانية" that includes:
- Live selected timeframe and data freshness.
- Latest completed candle anatomy and measurements.
- Detected pattern(s), confirmation status, direction and strength grade.
- Plain-language expert explanation: what the pattern means in this context and why.
- Support/resistance and trend context.
- Multi-timeframe consensus and conflicts.
- Confirmation trigger, invalidation level and WAIT reason.
- Pattern history and a searchable journal, with duplicate detection and timestamps.
- Clear empty/error states when history is incomplete or data is stale.

## Notification requirements
Notify only for meaningful confirmed events: a pattern confirmed, an important level rejected/broken, or an existing signal's TP/SL/invalidation/expiry milestone. Avoid noisy alerts for every candle. De-duplicate by symbol, timeframe, candle timestamp, pattern type and event.

## Test requirements
- Unit tests for candle geometry, boundary values, zero-range/malformed candles and every supported pattern family.
- Positive and negative fixtures for each pattern; verify false positives are rejected.
- Confirmed-vs-forming candle tests; stale and gapped data tests.
- Context tests: bullish pattern at support, bearish pattern at resistance, same pattern in the wrong context, and strong trend continuation.
- Multi-timeframe conflict tests and WAIT behavior.
- Regression tests for notification de-duplication, app restart persistence and target milestone sequencing.
- Backtest with spread/slippage, out-of-sample and walk-forward validation before displaying any historical probability.
- Run Android unit tests, APK build, emulator smoke tests and physical-device checks.

## Safety and truthfulness
No candlestick pattern guarantees a winning trade. Do not promise that an "expert" identifies every market move or always succeeds. Clearly distinguish pattern recognition from a validated trade signal. Current Biquote indicative feed is not direct XM data; direct XM quote verification and broker execution remain separate unresolved tasks.
