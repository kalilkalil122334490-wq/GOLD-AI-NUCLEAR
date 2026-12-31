# Signal quality and trade lifecycle requirements

## Objective
Generate fewer, higher-quality XAUUSD analytical signals at verified support/resistance reactions. A level touch alone is never a trade signal. The engine must evaluate the complete setup and return WAIT when evidence is incomplete or contradictory.

## Directional rules (standard price-action interpretation)
- At support: consider BUY only after a confirmed bullish rejection/reversal (for example, a completed bullish engulfing, hammer/pin bar with meaningful lower-wick rejection, or a confirmed break of a nearby lower-timeframe swing high).
- At resistance: consider SELL only after a confirmed bearish rejection/reversal (for example, a completed bearish engulfing, shooting-star/pin bar with meaningful upper-wick rejection, or a confirmed break of a nearby lower-timeframe swing low).
- A clean close through support/resistance is a breakout scenario, not a reversal. Do not fade a confirmed breakout; wait for retest/confirmation and assess the breakout direction.
- Do not invert these rules: BUY at support rejection; SELL at resistance rejection. If the user intended the opposite directions, confirm before changing the strategy.

## Mandatory validation before publishing BUY/SELL
1. Fresh, validated XAUUSD quote and continuous completed OHLC candles from one consistent feed; reject stale, gapped, malformed, or mismatched chart/quote data.
2. Identify support/resistance from confirmed swing structure and/or validated zones, not a single arbitrary line. Record level, timeframe, touch count, age, and distance from price.
3. Wait for candle close; never use a still-forming candle as reversal confirmation.
4. Confirm rejection structure: candle body, wick-to-body relationship, close location, and whether the candle closes back on the expected side of the level.
5. Check multi-timeframe trend/structure (M15/H1/H4) and momentum/volatility tools (EMA 20/50/200, RSI, MACD, ADX, ATR); conflicting evidence lowers grade or forces WAIT. Indicators are supporting evidence, not standalone triggers.
6. Check spread, volatility, session/news risk where data is available, and ensure entry/SL/targets are structurally valid with positive reward/risk after spread.
7. Require independent confirmations and a calibrated historical threshold. Do not display an unvalidated “80% success” claim. If sample size or out-of-sample calibration is insufficient, show probability unavailable and WAIT where the gate requires it.
8. Save the exact evidence snapshot, source timestamp, timeframe, level, trigger candle, entry, SL, TP1–TP6, expiry, invalidation, and strategy version for audit and outcome tracking.

## Trade-plan construction
- Direct BUY/SELL is an analytical signal based on current validated price, never represented as an executed broker order.
- Pending BUY LIMIT / SELL LIMIT / BUY STOP / SELL STOP remain shadow/analytical plans unless an officially verified XM execution integration is added.
- Every published plan must include entry zone, SL, TP1–TP6, risk/reward, spread assumption, issue time (Europe/Istanbul), expiry, and explicit invalidation/cancellation condition.
- Do not publish a plan if levels are missing, crossed, stale, too close for spread, or mathematically inconsistent.

## Outcome and notification lifecycle
- Track each signal independently through OPEN/ACTIVE, INVALIDATED, EXPIRED, and CLOSED states. Never silently reverse or erase a published signal.
- On a verified target hit, persist the event and notify in Arabic with the exact target: “تم تحقيق الهدف الأول TP1”, through “تم تحقيق الهدف السادس TP6”.
- Notify separately for SL, invalidation, expiry, and break-even/trailing-stop changes. Do not announce a target based on an unclosed candle or unverified price spike; use the configured bid/ask side and price-source rules.
- After TP1…TP6, show achieved targets, remaining targets, current SL, and whether the plan is still active. Prevent duplicate notifications for the same target after app restart or repeated feed events.
- If TP and SL can both be touched within the same OHLC candle and tick ordering is unavailable, mark the result AMBIGUOUS rather than guessing.
- Preserve a durable trade journal with signal ID, timestamps, evidence, target milestones, final outcome, and reason for invalidation.

## Required regression tests
- Support bullish rejection => BUY; resistance bearish rejection => SELL.
- Support/resistance touch without a completed reversal candle => WAIT.
- Forming candle cannot trigger a signal.
- Confirmed close through a level must not be labelled a reversal.
- Conflicting higher-timeframe structure, stale feed, candle gap, excessive spread, or invalid reward/risk => WAIT.
- Each TP1–TP6 event is emitted once only, in order, with no premature notification.
- SL, expiry, invalidation, restart recovery, duplicate tick, and ambiguous same-candle TP/SL cases are covered.
- Run unit tests, build APK, emulator smoke tests, then physical XM/MT5 comparison before claiming broker-level accuracy.

## Explicit limitations
The current indicative third-party XAUUSD feed is not direct XM market data. Session schedule and M1 range expansion are not proof of actual liquidity entering the market. No analytical signal or shadow pending plan is a broker execution confirmation.
