"""Additional deterministic technical indicators for OHLCV candle series.

All functions return the latest value (or None when history is insufficient).
These are descriptive measurements, not standalone trade instructions.
"""
from __future__ import annotations

from math import isfinite
from typing import Sequence

from .analysis import Candle


def _valid_period(period: int) -> None:
    if period <= 0:
        raise ValueError("period must be positive")


def sma(values: Sequence[float], period: int) -> float | None:
    _valid_period(period)
    if len(values) < period:
        return None
    window = values[-period:]
    if not all(isfinite(v) for v in window):
        raise ValueError("values must be finite")
    return sum(window) / period


def bollinger(values: Sequence[float], period: int = 20, deviations: float = 2.0) -> tuple[float, float, float] | None:
    _valid_period(period)
    if deviations <= 0:
        raise ValueError("deviations must be positive")
    if len(values) < period:
        return None
    window = values[-period:]
    if not all(isfinite(v) for v in window):
        raise ValueError("values must be finite")
    middle = sum(window) / period
    variance = sum((v - middle) ** 2 for v in window) / period
    width = deviations * variance ** 0.5
    return middle, middle + width, middle - width


def macd(values: Sequence[float], fast: int = 12, slow: int = 26, signal: int = 9) -> tuple[float, float, float] | None:
    """Return MACD line, signal line and histogram using consistently seeded EMAs."""
    _valid_period(fast)
    _valid_period(slow)
    _valid_period(signal)
    if fast >= slow:
        raise ValueError("fast period must be smaller than slow period")
    if not all(isfinite(v) for v in values):
        raise ValueError("values must be finite")
    if len(values) < slow + signal - 1:
        return None

    def ema_series(period: int) -> list[float]:
        alpha = 2.0 / (period + 1)
        current = sum(values[:period]) / period
        result = [current]
        for value in values[period:]:
            current = alpha * value + (1 - alpha) * current
            result.append(current)
        return result

    fast_values = ema_series(fast)
    slow_values = ema_series(slow)
    offset = slow - fast
    line_values = [fast_values[i + offset] - slow_values[i] for i in range(len(slow_values))]
    alpha_signal = 2.0 / (signal + 1)
    signal_line = sum(line_values[:signal]) / signal
    for value in line_values[signal:]:
        signal_line = alpha_signal * value + (1 - alpha_signal) * signal_line
    line = line_values[-1]
    return line, signal_line, line - signal_line


def stochastic(candles: Sequence[Candle], k_period: int = 14, d_period: int = 3) -> tuple[float, float] | None:
    _valid_period(k_period)
    _valid_period(d_period)
    if len(candles) < k_period + d_period - 1:
        return None
    k_values = []
    for end in range(len(candles) - d_period + 1, len(candles) + 1):
        window = candles[end-k_period:end]
        highest = max(c.high for c in window)
        lowest = min(c.low for c in window)
        close = candles[end-1].close
        k_values.append(50.0 if highest == lowest else 100 * (close - lowest) / (highest - lowest))
    return k_values[-1], sum(k_values) / d_period


def williams_r(candles: Sequence[Candle], period: int = 14) -> float | None:
    _valid_period(period)
    if len(candles) < period:
        return None
    window = candles[-period:]
    highest, lowest = max(c.high for c in window), min(c.low for c in window)
    if highest == lowest:
        return -50.0
    return -100 * (highest - window[-1].close) / (highest - lowest)


def cci(candles: Sequence[Candle], period: int = 20) -> float | None:
    _valid_period(period)
    if len(candles) < period:
        return None
    typical = [(c.high + c.low + c.close) / 3 for c in candles[-period:]]
    mean = sum(typical) / period
    deviation = sum(abs(v - mean) for v in typical) / period
    if deviation == 0:
        return 0.0
    return (typical[-1] - mean) / (0.015 * deviation)


def obv(candles: Sequence[Candle]) -> float | None:
    if len(candles) < 2:
        return None
    total = 0.0
    for previous, current in zip(candles, candles[1:]):
        if current.close > previous.close:
            total += current.volume
        elif current.close < previous.close:
            total -= current.volume
    return total


def vwap(candles: Sequence[Candle]) -> float | None:
    if not candles:
        return None
    volume_sum = sum(c.volume for c in candles)
    if volume_sum <= 0:
        return None
    return sum(((c.high + c.low + c.close) / 3) * c.volume for c in candles) / volume_sum


def donchian(candles: Sequence[Candle], period: int = 20) -> tuple[float, float, float] | None:
    _valid_period(period)
    if len(candles) < period:
        return None
    window = candles[-period:]
    upper = max(c.high for c in window)
    lower = min(c.low for c in window)
    return upper, lower, (upper + lower) / 2


def adx(candles: Sequence[Candle], period: int = 14) -> tuple[float, float, float] | None:
    """Return (ADX, +DI, -DI) using Wilder smoothing, including the newest bar."""
    _valid_period(period)
    if len(candles) < 2 * period + 1:
        return None
    plus_dm, minus_dm, true_ranges = [], [], []
    for prev, cur in zip(candles, candles[1:]):
        up, down = cur.high - prev.high, prev.low - cur.low
        plus_dm.append(up if up > down and up > 0 else 0.0)
        minus_dm.append(down if down > up and down > 0 else 0.0)
        true_ranges.append(max(cur.high-cur.low, abs(cur.high-prev.close), abs(cur.low-prev.close)))

    tr = sum(true_ranges[:period])
    plus = sum(plus_dm[:period])
    minus = sum(minus_dm[:period])
    dx_values = []
    for i in range(period, len(true_ranges)):
        tr = tr - tr / period + true_ranges[i]
        plus = plus - plus / period + plus_dm[i]
        minus = minus - minus / period + minus_dm[i]
        if tr <= 0:
            dx_values.append(0.0)
            continue
        pdi, mdi = 100 * plus / tr, 100 * minus / tr
        denominator = pdi + mdi
        dx_values.append(0.0 if denominator == 0 else 100 * abs(pdi - mdi) / denominator)
    if len(dx_values) < period:
        return None
    value = sum(dx_values[:period]) / period
    for dx in dx_values[period:]:
        value = ((period - 1) * value + dx) / period
    pdi = 100 * plus / tr if tr else 0.0
    mdi = 100 * minus / tr if tr else 0.0
    return value, pdi, mdi


def classic_pivots(previous_high: float, previous_low: float, previous_close: float) -> dict[str, float]:
    if not all(isfinite(v) for v in (previous_high, previous_low, previous_close)):
        raise ValueError("pivot inputs must be finite")
    if previous_high < previous_low:
        raise ValueError("previous_high must be >= previous_low")
    pivot = (previous_high + previous_low + previous_close) / 3
    return {
        "pivot": pivot,
        "r1": 2 * pivot - previous_low,
        "s1": 2 * pivot - previous_high,
        "r2": pivot + (previous_high - previous_low),
        "s2": pivot - (previous_high - previous_low),
    }
