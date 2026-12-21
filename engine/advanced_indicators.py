"""Expanded technical indicator library for OHLC candles.

Indicators are descriptive tools, not standalone signals. Volume-based outputs
use the volume field supplied by the feed; on spot FX/CFD feeds this may be
broker tick volume, not centralized exchange volume.
"""
from __future__ import annotations

from math import atan, isfinite, log, pi
from typing import Sequence

from .analysis import Candle, atr, ema


def _period(period: int) -> None:
    if period < 1:
        raise ValueError("period must be positive")


def _finite(values: Sequence[float]) -> None:
    if not all(isfinite(v) for v in values):
        raise ValueError("values must be finite")


def wma(values: Sequence[float], period: int) -> float | None:
    _period(period)
    if len(values) < period:
        return None
    window = values[-period:]
    _finite(window)
    denominator = period * (period + 1) / 2
    return sum(value * weight for weight, value in enumerate(window, 1)) / denominator


def dema(values: Sequence[float], period: int) -> float | None:
    _period(period)
    if len(values) < 2 * period - 1:
        return None
    first_series = []
    alpha = 2 / (period + 1)
    current = sum(values[:period]) / period
    first_series.extend([None] * (period - 1))
    first_series.append(current)
    for value in values[period:]:
        current = alpha * value + (1 - alpha) * current
        first_series.append(current)
    valid = [v for v in first_series if v is not None]
    second = ema(valid, period)
    return None if second is None else 2 * current - second


def tema(values: Sequence[float], period: int) -> float | None:
    _period(period)
    if len(values) < 3 * period - 2:
        return None
    alpha = 2 / (period + 1)
    e1 = sum(values[:period]) / period
    s1 = [e1]
    for x in values[period:]:
        e1 = alpha * x + (1 - alpha) * e1
        s1.append(e1)
    e2 = sum(s1[:period]) / period
    s2 = [e2]
    for x in s1[period:]:
        e2 = alpha * x + (1 - alpha) * e2
        s2.append(e2)
    e3 = sum(s2[:period]) / period
    for x in s2[period:]:
        e3 = alpha * x + (1 - alpha) * e3
    return 3 * e1 - 3 * e2 + e3


def hma(values: Sequence[float], period: int) -> float | None:
    _period(period)
    half, root = max(1, period // 2), max(1, int(period ** 0.5))
    if len(values) < period + root - 1:
        return None
    # Build the full WMA series of (2*WMA(n/2) - WMA(n)).
    raw = []
    for end in range(period, len(values) + 1):
        a = wma(values[:end], half)
        b = wma(values[:end], period)
        raw.append(2 * a - b)
    return wma(raw, root)


def keltner(candles: Sequence[Candle], ema_period: int = 20,
            atr_period: int = 10, multiplier: float = 2.0) -> tuple[float, float, float] | None:
    _period(ema_period)
    _period(atr_period)
    if multiplier <= 0:
        raise ValueError("multiplier must be positive")
    if len(candles) < max(ema_period, atr_period + 1):
        return None
    middle = ema([c.close for c in candles], ema_period)
    volatility = atr(candles, atr_period)
    if middle is None or volatility is None:
        return None
    return middle, middle + multiplier * volatility, middle - multiplier * volatility


def mfi(candles: Sequence[Candle], period: int = 14) -> float | None:
    _period(period)
    if len(candles) < period + 1:
        return None
    positive = negative = 0.0
    typical = [(c.high + c.low + c.close) / 3 for c in candles]
    for i in range(len(candles) - period, len(candles)):
        flow = typical[i] * candles[i].volume
        if typical[i] > typical[i - 1]:
            positive += flow
        elif typical[i] < typical[i - 1]:
            negative += flow
    if positive == 0 and negative == 0:
        return 50.0
    if negative == 0:
        return 100.0
    if positive == 0:
        return 0.0
    return 100 - 100 / (1 + positive / negative)


def chaikin_money_flow(candles: Sequence[Candle], period: int = 20) -> float | None:
    _period(period)
    if len(candles) < period:
        return None
    window = candles[-period:]
    total_volume = sum(c.volume for c in window)
    if total_volume <= 0:
        return None
    flow_volume = 0.0
    for c in window:
        spread = c.high - c.low
        multiplier = 0.0 if spread == 0 else (2 * c.close - c.high - c.low) / spread
        flow_volume += multiplier * c.volume
    return flow_volume / total_volume


def aroon(candles: Sequence[Candle], period: int = 25) -> tuple[float, float] | None:
    _period(period)
    if len(candles) < period:
        return None
    window = candles[-period:]
    highs = [c.high for c in window]
    lows = [c.low for c in window]
    high_age = len(window) - 1 - max(i for i, x in enumerate(highs) if x == max(highs))
    low_age = len(window) - 1 - max(i for i, x in enumerate(lows) if x == min(lows))
    scale = 100 / period
    return (period - high_age) * scale, (period - low_age) * scale


def choppiness(candles: Sequence[Candle], period: int = 14) -> float | None:
    _period(period)
    if len(candles) < period + 1:
        return None
    ranges = []
    for prev, cur in zip(candles[-period-1:-1], candles[-period:]):
        ranges.append(max(cur.high - cur.low, abs(cur.high - prev.close),
                          abs(cur.low - prev.close)))
    highest = max(c.high for c in candles[-period:])
    lowest = min(c.low for c in candles[-period:])
    span = highest - lowest
    if span <= 0 or sum(ranges) <= 0:
        return None
    return 100 * log(sum(ranges) / span) / log(period)


def rate_of_change(values: Sequence[float], period: int = 12) -> float | None:
    _period(period)
    if len(values) <= period:
        return None
    _finite(values[-period-1:])
    base = values[-period-1]
    if base == 0:
        return None
    return 100 * (values[-1] - base) / base


def momentum(values: Sequence[float], period: int = 10) -> float | None:
    _period(period)
    if len(values) <= period:
        return None
    _finite(values[-period-1:])
    return values[-1] - values[-period-1]


def fisher_transform(candles: Sequence[Candle], period: int = 10) -> float | None:
    _period(period)
    if len(candles) < period:
        return None
    window = candles[-period:]
    highest = max(c.high for c in window)
    lowest = min(c.low for c in window)
    if highest <= lowest:
        return 0.0
    price = (candles[-1].high + candles[-1].low) / 2
    normalized = 2 * ((price - lowest) / (highest - lowest) - 0.5)
    normalized = max(-0.999, min(0.999, normalized))
    return 0.5 * log((1 + normalized) / (1 - normalized))


def ichimoku(candles: Sequence[Candle], tenkan: int = 9, kijun: int = 26,
             senkou_b: int = 52) -> dict[str, float] | None:
    for p in (tenkan, kijun, senkou_b):
        _period(p)
    if len(candles) < senkou_b:
        return None

    def midpoint(period: int) -> float:
        window = candles[-period:]
        return (max(c.high for c in window) + min(c.low for c in window)) / 2

    conversion = midpoint(tenkan)
    base = midpoint(kijun)
    span_a = (conversion + base) / 2
    span_b = midpoint(senkou_b)
    # Values are current calculations; chart renderer may plot spans forward
    # and Chikou backward. Never shift input data to create future information.
    return {"tenkan": conversion, "kijun": base, "senkou_a": span_a,
            "senkou_b": span_b, "chikou_source_close": candles[-1].close}


def heikin_ashi(candles: Sequence[Candle]) -> list[dict[str, float]]:
    """Return smoothed display candles; never use their synthetic prices as fills."""
    result = []
    previous_open = previous_close = None
    for c in candles:
        ha_close = (c.open + c.high + c.low + c.close) / 4
        ha_open = (c.open + c.close) / 2 if previous_open is None else (previous_open + previous_close) / 2
        result.append({"open": ha_open, "high": max(c.high, ha_open, ha_close),
                       "low": min(c.low, ha_open, ha_close), "close": ha_close})
        previous_open, previous_close = ha_open, ha_close
    return result


def parabolic_sar(candles: Sequence[Candle], step: float = 0.02,
                  maximum: float = 0.20) -> float | None:
    """Return latest Wilder-style Parabolic SAR point."""
    if len(candles) < 2:
        return None
    if step <= 0 or maximum < step:
        raise ValueError("require 0 < step <= maximum")
    is_up = candles[1].close >= candles[0].close
    sar = min(candles[0].low, candles[1].low) if is_up else max(candles[0].high, candles[1].high)
    extreme = max(c.high for c in candles[:2]) if is_up else min(c.low for c in candles[:2])
    acceleration = step
    for i in range(2, len(candles)):
        current, previous = candles[i], candles[i - 1]
        candidate = sar + acceleration * (extreme - sar)
        if is_up:
            candidate = min(candidate, previous.low, candles[i - 2].low)
            if current.low < candidate:
                is_up, sar, extreme, acceleration = False, extreme, current.low, step
            else:
                sar = candidate
                if current.high > extreme:
                    extreme, acceleration = current.high, min(maximum, acceleration + step)
        else:
            candidate = max(candidate, previous.high, candles[i - 2].high)
            if current.high > candidate:
                is_up, sar, extreme, acceleration = True, extreme, current.high, step
            else:
                sar = candidate
                if current.low < extreme:
                    extreme, acceleration = current.low, min(maximum, acceleration + step)
    return sar


def supertrend(candles: Sequence[Candle], period: int = 10,
               multiplier: float = 3.0) -> tuple[float, str] | None:
    """Return latest Supertrend line and trend direction (UP/DOWN)."""
    _period(period)
    if multiplier <= 0:
        raise ValueError("multiplier must be positive")
    if len(candles) < period + 1:
        return None
    trs = []
    for prev, cur in zip(candles, candles[1:]):
        trs.append(max(cur.high-cur.low, abs(cur.high-prev.close), abs(cur.low-prev.close)))
    # Wilder ATR seeded with the first complete period.
    current_atr = sum(trs[:period]) / period
    atr_series = [None] * period + [current_atr]
    for tr in trs[period:]:
        current_atr = ((period - 1) * current_atr + tr) / period
        atr_series.append(current_atr)
    final_upper = final_lower = None
    trend = "UP"
    line = None
    for i in range(period, len(candles)):
        current = candles[i]
        mid = (current.high + current.low) / 2
        upper = mid + multiplier * atr_series[i]
        lower = mid - multiplier * atr_series[i]
        if final_upper is None:
            final_upper, final_lower = upper, lower
            trend = "UP" if current.close >= mid else "DOWN"
        else:
            prev_close = candles[i - 1].close
            final_upper = upper if upper < final_upper or prev_close > final_upper else final_upper
            final_lower = lower if lower > final_lower or prev_close < final_lower else final_lower
            if trend == "DOWN" and current.close > final_upper:
                trend = "UP"
            elif trend == "UP" and current.close < final_lower:
                trend = "DOWN"
        line = final_lower if trend == "UP" else final_upper
    return None if line is None else (line, trend)


def vortex(candles: Sequence[Candle], period: int = 14) -> tuple[float, float] | None:
    _period(period)
    if len(candles) < period + 1:
        return None
    positive = negative = tr_sum = 0.0
    for previous, current in zip(candles[-period-1:-1], candles[-period:]):
        positive += abs(current.high - previous.low)
        negative += abs(current.low - previous.high)
        tr_sum += max(current.high-current.low, abs(current.high-previous.close),
                      abs(current.low-previous.close))
    if tr_sum <= 0:
        return None
    return positive / tr_sum, negative / tr_sum


def vwma(candles: Sequence[Candle], period: int = 20) -> float | None:
    _period(period)
    if len(candles) < period:
        return None
    window = candles[-period:]
    volume = sum(c.volume for c in window)
    if volume <= 0:
        return None
    return sum(c.close * c.volume for c in window) / volume


def ultimate_oscillator(candles: Sequence[Candle], short: int = 7,
                        medium: int = 14, long: int = 28) -> float | None:
    for p in (short, medium, long):
        _period(p)
    if not short < medium < long or len(candles) < long + 1:
        return None
    buying_pressure = []
    true_range = []
    for prev, cur in zip(candles, candles[1:]):
        buying_pressure.append(cur.close - min(cur.low, prev.close))
        true_range.append(max(cur.high, prev.close) - min(cur.low, prev.close))

    def average_ratio(period: int) -> float:
        bp = sum(buying_pressure[-period:])
        tr = sum(true_range[-period:])
        return 0.0 if tr <= 0 else bp / tr

    return 100 * (4 * average_ratio(short) + 2 * average_ratio(medium)
                  + average_ratio(long)) / 7


def elder_ray(candles: Sequence[Candle], period: int = 13) -> tuple[float, float] | None:
    _period(period)
    if len(candles) < period:
        return None
    average = ema([c.close for c in candles], period)
    if average is None:
        return None
    return candles[-1].high - average, candles[-1].low - average
