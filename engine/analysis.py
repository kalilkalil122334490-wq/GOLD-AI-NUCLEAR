"""Deterministic, testable XAUUSD indicator and signal-scoring core.

This module deliberately does not fetch prices or execute trades. Callers must
supply timestamped OHLC candles from a verified source.
"""
from __future__ import annotations

from dataclasses import dataclass
from math import isfinite
from typing import Iterable, Sequence


@dataclass(frozen=True)
class Candle:
    timestamp: int
    open: float
    high: float
    low: float
    close: float
    volume: float = 0.0

    def validate(self) -> None:
        values = (self.open, self.high, self.low, self.close, self.volume)
        if not all(isfinite(v) for v in values):
            raise ValueError("Candle values must be finite numbers")
        if self.timestamp <= 0:
            raise ValueError("Candle timestamp must be positive")
        if self.low > min(self.open, self.close) or self.high < max(self.open, self.close):
            raise ValueError("Invalid OHLC range")
        if self.low > self.high or self.volume < 0:
            raise ValueError("Invalid candle low/high or volume")


@dataclass(frozen=True)
class Signal:
    direction: str
    confidence: float
    reasons: tuple[str, ...]
    warnings: tuple[str, ...]
    entry: float | None = None
    stop_loss: float | None = None
    take_profit_1: float | None = None
    take_profit_2: float | None = None


def ema(values: Sequence[float], period: int) -> float | None:
    if period <= 0:
        raise ValueError("period must be positive")
    if len(values) < period:
        return None
    alpha = 2.0 / (period + 1)
    result = sum(values[:period]) / period
    for value in values[period:]:
        result = alpha * value + (1 - alpha) * result
    return result


def rsi(values: Sequence[float], period: int = 14) -> float | None:
    if period <= 0:
        raise ValueError("period must be positive")
    if len(values) < period + 1:
        return None
    gains = [max(values[i] - values[i - 1], 0.0) for i in range(1, len(values))]
    losses = [max(values[i - 1] - values[i], 0.0) for i in range(1, len(values))]
    avg_gain = sum(gains[:period]) / period
    avg_loss = sum(losses[:period]) / period
    for gain, loss in zip(gains[period:], losses[period:]):
        avg_gain = ((period - 1) * avg_gain + gain) / period
        avg_loss = ((period - 1) * avg_loss + loss) / period
    if avg_loss == 0:
        return 100.0 if avg_gain > 0 else 50.0
    rs = avg_gain / avg_loss
    return 100.0 - (100.0 / (1.0 + rs))


def atr(candles: Sequence[Candle], period: int = 14) -> float | None:
    if period <= 0:
        raise ValueError("period must be positive")
    if len(candles) < period + 1:
        return None
    ranges = []
    for previous, current in zip(candles, candles[1:]):
        ranges.append(max(
            current.high - current.low,
            abs(current.high - previous.close),
            abs(current.low - previous.close),
        ))
    value = sum(ranges[:period]) / period
    for current_range in ranges[period:]:
        value = ((period - 1) * value + current_range) / period
    return value


def swing_points(candles: Sequence[Candle], left: int = 2, right: int = 2) -> tuple[list[tuple[int, float]], list[tuple[int, float]]]:
    """Return confirmed swing highs/lows as (index, price); no future look-ahead beyond right bars."""
    if left < 1 or right < 1:
        raise ValueError("left and right must be at least 1")
    highs: list[tuple[int, float]] = []
    lows: list[tuple[int, float]] = []
    for i in range(left, len(candles) - right):
        window = candles[i-left:i+right+1]
        if candles[i].high == max(c.high for c in window) and sum(c.high == candles[i].high for c in window) == 1:
            highs.append((i, candles[i].high))
        if candles[i].low == min(c.low for c in window) and sum(c.low == candles[i].low for c in window) == 1:
            lows.append((i, candles[i].low))
    return highs, lows


def analyze(candles: Iterable[Candle], *, min_confidence: float = 0.70) -> Signal:
    """Score basic trend/momentum evidence; return WAIT unless evidence is adequate."""
    data = list(candles)
    if not 0.5 <= min_confidence <= 1.0:
        raise ValueError("min_confidence must be between 0.5 and 1.0")
    if len(data) < 35:
        return Signal("WAIT", 0.0, (), ("Insufficient candles: at least 35 are required.",))
    for candle in data:
        candle.validate()
    if any(b.timestamp <= a.timestamp for a, b in zip(data, data[1:])):
        return Signal("WAIT", 0.0, (), ("Candles are not strictly chronological.",))

    closes = [c.close for c in data]
    fast = ema(closes, 9)
    slow = ema(closes, 21)
    momentum = rsi(closes, 14)
    volatility = atr(data, 14)
    if None in (fast, slow, momentum, volatility) or volatility == 0:
        return Signal("WAIT", 0.0, (), ("Indicator data is incomplete or volatility is zero.",))

    long_score = 0.0
    short_score = 0.0
    reasons: list[str] = []
    if fast > slow:
        long_score += 0.35
        reasons.append("EMA 9 is above EMA 21")
    elif fast < slow:
        short_score += 0.35
        reasons.append("EMA 9 is below EMA 21")

    if closes[-1] > fast:
        long_score += 0.20
        reasons.append("Last close is above EMA 9")
    elif closes[-1] < fast:
        short_score += 0.20
        reasons.append("Last close is below EMA 9")

    if 52 <= momentum <= 68:
        long_score += 0.25
        reasons.append("RSI supports positive momentum without extreme overbought reading")
    elif 32 <= momentum <= 48:
        short_score += 0.25
        reasons.append("RSI supports negative momentum without extreme oversold reading")

    # A close near the candle extreme is a small confirmation, not a standalone trigger.
    last = data[-1]
    candle_range = last.high - last.low
    if candle_range > 0 and last.close >= last.low + 0.75 * candle_range:
        long_score += 0.10
    elif candle_range > 0 and last.close <= last.low + 0.25 * candle_range:
        short_score += 0.10

    difference = abs(long_score - short_score)
    best = max(long_score, short_score)
    warnings: list[str] = []
    if difference < 0.25:
        warnings.append("Conflicting or weak directional evidence.")
        return Signal("WAIT", round(best, 3), tuple(reasons), tuple(warnings))
    if best < min_confidence:
        warnings.append("Evidence score is below the configured signal threshold.")
        return Signal("WAIT", round(best, 3), tuple(reasons), tuple(warnings))

    direction = "BUY" if long_score > short_score else "SELL"
    entry = last.close
    # ATR-based illustrative levels; broker tick size, spread and contract rules
    # must be applied by a separately verified risk/execution layer.
    risk = 1.5 * volatility
    if direction == "BUY":
        stop = entry - risk
        tp1, tp2 = entry + risk, entry + 2 * risk
    else:
        stop = entry + risk
        tp1, tp2 = entry - risk, entry - 2 * risk
    return Signal(direction, round(best, 3), tuple(reasons), tuple(warnings),
                  round(entry, 5), round(stop, 5), round(tp1, 5), round(tp2, 5))
