"""Time-bounded XAUUSD scenarios with explicit executable quote validation.

This module does not fetch prices or execute trades. A directional plan is
issued only when a fresh, valid bid/ask quote is supplied by the caller.
Evidence scores are not calibrated probabilities.
"""
from __future__ import annotations

from dataclasses import dataclass
from math import isfinite
from typing import Sequence

from .analysis import Candle, atr, ema, rsi


@dataclass(frozen=True)
class MarketQuote:
    symbol: str
    bid: float
    ask: float
    timestamp: int
    source: str


@dataclass(frozen=True)
class HorizonPlan:
    horizon_hours: int
    direction: str
    entry: float | None
    stop_loss: float | None
    take_profit_1: float | None
    take_profit_2: float | None
    take_profit_3: float | None
    expires_at: int | None
    evidence_score: float
    reasons: tuple[str, ...]
    warnings: tuple[str, ...]


def build_horizon_plan(
    candles: Sequence[Candle],
    *,
    horizon_hours: int,
    now_timestamp: int,
    quote: MarketQuote | None = None,
    confirmation_candles: Sequence[Candle] | None = None,
    max_data_age_seconds: int = 1800,
    max_confirmation_age_seconds: int = 14_400,
    max_quote_age_seconds: int = 15,
    max_spread_atr_ratio: float = 0.15,
    min_evidence_score: float = 0.65,
) -> HorizonPlan:
    """Build a 2h/4h scenario; WAIT unless candles and executable quote are valid.

    Primary candles should normally be M15; confirmation candles are typically
    H1/H4. Timeframe identity must be guaranteed by the feed adapter/caller.
    BUY entries use ask; SELL entries use bid. Broker-specific tick/lot rules
    and slippage still belong in a separate risk adapter.
    """
    if horizon_hours not in (2, 4):
        raise ValueError("horizon_hours must be 2 or 4")
    if now_timestamp <= 0 or max_data_age_seconds <= 0:
        raise ValueError("timestamps and max_data_age_seconds must be positive")
    if max_confirmation_age_seconds <= 0 or max_quote_age_seconds <= 0:
        raise ValueError("quote and confirmation age limits must be positive")
    if not 0 < max_spread_atr_ratio <= 1:
        raise ValueError("max_spread_atr_ratio must be in (0, 1]")
    if not 0.5 <= min_evidence_score <= 1.0:
        raise ValueError("min_evidence_score must be between 0.5 and 1.0")

    def wait(warning: str) -> HorizonPlan:
        return HorizonPlan(horizon_hours, "WAIT", None, None, None, None, None,
                           None, 0.0, (), (warning,))

    data = list(candles)
    if len(data) < 55:
        return wait("At least 55 primary candles are required.")
    try:
        for candle in data:
            candle.validate()
    except (ValueError, TypeError) as exc:
        return wait(f"Invalid candle data: {exc}")
    if any(b.timestamp <= a.timestamp for a, b in zip(data, data[1:])):
        return wait("Primary candles are not strictly chronological.")
    if data[-1].timestamp > now_timestamp or now_timestamp - data[-1].timestamp > max_data_age_seconds:
        return wait("Market data is stale or timestamped in the future.")
    if quote is None:
        return wait("A verified bid/ask quote is required; candle close is not an executable entry.")
    if quote.symbol.strip().upper() not in ("XAUUSD", "GOLD"):
        return wait("Quote symbol is not XAUUSD.")
    if not quote.source.strip():
        return wait("Quote source is missing.")
    if not all(isfinite(v) for v in (quote.bid, quote.ask)):
        return wait("Quote prices must be finite.")
    if quote.bid <= 0 or quote.ask < quote.bid:
        return wait("Bid/ask quote is invalid.")
    if quote.timestamp <= 0 or quote.timestamp > now_timestamp or now_timestamp - quote.timestamp > max_quote_age_seconds:
        return wait("Bid/ask quote is stale or timestamped in the future.")

    closes = [c.close for c in data]
    fast, slow = ema(closes, 20), ema(closes, 50)
    momentum, volatility = rsi(closes, 14), atr(data, 14)
    if fast is None or slow is None or momentum is None or volatility is None or volatility <= 0:
        return wait("Indicator warm-up is incomplete or volatility is zero.")
    spread = quote.ask - quote.bid
    if spread > volatility * max_spread_atr_ratio:
        return wait("Spread is too wide relative to current ATR.")

    if confirmation_candles is not None:
        confirm = list(confirmation_candles)
        if len(confirm) < 50:
            return wait("Higher-timeframe confirmation needs at least 50 candles.")
        try:
            for candle in confirm:
                candle.validate()
        except (ValueError, TypeError) as exc:
            return wait(f"Invalid confirmation data: {exc}")
        if any(b.timestamp <= a.timestamp for a, b in zip(confirm, confirm[1:])):
            return wait("Confirmation candles are not strictly chronological.")
        if confirm[-1].timestamp > data[-1].timestamp:
            return wait("Higher-timeframe confirmation is newer than primary data.")
        if data[-1].timestamp - confirm[-1].timestamp > max_confirmation_age_seconds:
            return wait("Higher-timeframe confirmation is stale.")
        c_fast, c_slow = ema([c.close for c in confirm], 20), ema([c.close for c in confirm], 50)
        if c_fast is None or c_slow is None:
            return wait("Higher-timeframe indicator warm-up is incomplete.")
    else:
        c_fast = c_slow = None

    long_score = short_score = 0.0
    reasons: list[str] = []
    if fast > slow:
        long_score += 0.30
        reasons.append("Primary timeframe EMA20 > EMA50")
    elif fast < slow:
        short_score += 0.30
        reasons.append("Primary timeframe EMA20 < EMA50")
    if closes[-1] > fast:
        long_score += 0.20
        reasons.append("Price is above primary EMA20")
    elif closes[-1] < fast:
        short_score += 0.20
        reasons.append("Price is below primary EMA20")
    if 52 <= momentum <= 68:
        long_score += 0.20
        reasons.append("RSI momentum supports buyers")
    elif 32 <= momentum <= 48:
        short_score += 0.20
        reasons.append("RSI momentum supports sellers")

    if c_fast is not None and c_slow is not None:
        if c_fast > c_slow:
            long_score += 0.30
            reasons.append("Higher timeframe confirms bullish trend")
        elif c_fast < c_slow:
            short_score += 0.30
            reasons.append("Higher timeframe confirms bearish trend")
        else:
            return wait("Higher-timeframe trend is neutral.")

    difference = abs(long_score - short_score)
    best = max(long_score, short_score)
    if difference < 0.25 or best < min_evidence_score:
        return HorizonPlan(horizon_hours, "WAIT", None, None, None, None, None,
                           now_timestamp + horizon_hours * 3600, round(best, 3),
                           tuple(reasons), ("Evidence is weak or conflicting; no entry is issued.",))

    direction = "BUY" if long_score > short_score else "SELL"
    entry = quote.ask if direction == "BUY" else quote.bid
    risk_distance = volatility * (1.25 if horizon_hours == 2 else 1.75)
    if direction == "BUY":
        stop = entry - risk_distance
        targets = (entry + risk_distance, entry + 2 * risk_distance, entry + 3 * risk_distance)
    else:
        stop = entry + risk_distance
        targets = (entry - risk_distance, entry - 2 * risk_distance, entry - 3 * risk_distance)
    return HorizonPlan(
        horizon_hours, direction, round(entry, 5), round(stop, 5),
        round(targets[0], 5), round(targets[1], 5), round(targets[2], 5),
        now_timestamp + horizon_hours * 3600, round(best, 3), tuple(reasons),
        ("Entry uses executable ask for BUY / bid for SELL.",
         "Apply verified broker tick value, lot step, commission and slippage before sizing.")
    )
