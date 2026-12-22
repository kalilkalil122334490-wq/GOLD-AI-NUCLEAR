# GOLD AI NUCLEAR

**Independent XAUUSD trading-intelligence platform for Android, using an indicative public gold feed (Biquote) with JustMarkets as the user's broker context.**

GOLD AI NUCLEAR is being developed as a gold-specific research and decision-support system. It is not connected to a live broker account yet and does not place trades.

## Product scope

- Initial Android integration with the public Biquote XAUUSD REST quote and OHLC endpoints (indicative feed; not a JustMarkets execution quote).
- Native candlestick chart with M1, M5, M15, M30, H1, H4 and D1 views (initial implementation; build/device verification pending).
- Multi-timeframe technical analysis: EMA, RSI, ATR, swing highs/lows, support/resistance, trendlines and Fibonacci.
- Pattern and market-structure detection, liquidity sweeps and false-breakout analysis when sufficient data exists.
- Economic-calendar/news context with source timestamps.
- Evidence-scored BUY / SELL / WAIT decisions with entry, invalidation, stop and targets.
- Conservative signal gate: conflicting, stale or incomplete evidence must produce WAIT, not a forced trade.
- Risk controls, trade journal and Android push notifications.
- Persistent SQLite trade-outcome memory for local app storage; the Python storage adapter is implemented and tested, but is not yet wired into Android.
- Automated tests and walk-forward evaluation before any strategy is considered production-ready.

## Repository layout

```
engine/                 Python analysis engine
tests/                  Automated engine tests
android/                Android application (planned)
.github/workflows/      Continuous integration
```

## Run the engine tests

Python 3.11+:

```bash
python -m unittest discover -s tests -v
```

## Safety and data integrity

- No hard-coded API keys, broker passwords or Telegram tokens. Use environment variables / secret storage.
- Never treat demo candles or sample payloads as live market data.
- Every market-data record must carry its source and timestamp.
- No signal is guaranteed. The engine may return WAIT whenever evidence is insufficient or contradictory.
- Broker execution is out of scope until data quality, risk controls and paper-trading tests pass.
- Store SQLite trade journals in private application storage, never in the Git repository.

## Current status

The Python analysis core and trade-memory adapter are covered by unit tests. An initial Biquote quote/candle adapter and Android REST polling/chart UI have been added on a feature branch. Live provider payload validation, Android build/device testing, streaming updates, production signals, news integration and push notifications remain unverified or incomplete.
