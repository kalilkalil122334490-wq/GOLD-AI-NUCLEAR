"""OHLC-derived chart-structure helpers.

All detections are heuristic annotations, not execution signals. A pivot is
reported only at its confirmation bar (right-side candles have elapsed), which
avoids repainting historical annotations with future candles.
"""
from __future__ import annotations

from math import isfinite
from typing import Any, Iterable, Mapping, Sequence


def _validate(candles: Sequence[Mapping[str, Any]]) -> None:
    if len(candles) < 3:
        raise ValueError("at least three candles are required")
    for index, candle in enumerate(candles):
        for key in ("high", "low", "close"):
            value = candle.get(key)
            if not isinstance(value, (int, float)) or not isfinite(value):
                raise ValueError(f"candle {index} has invalid {key}")
        if candle["high"] < candle["low"]:
            raise ValueError(f"candle {index} high is below low")
        if not candle["low"] <= candle["close"] <= candle["high"]:
            raise ValueError(f"candle {index} close is outside its range")


def confirmed_pivots(
    candles: Sequence[Mapping[str, Any]], *, left: int = 3, right: int = 3
) -> list[dict[str, Any]]:
    """Return confirmed swing highs/lows with their confirmation index."""
    _validate(candles)
    if left < 1 or right < 1:
        raise ValueError("left and right must be positive")
    pivots: list[dict[str, Any]] = []
    for i in range(left, len(candles) - right):
        window = candles[i-left:i+right+1]
        high = float(candles[i]["high"])
        low = float(candles[i]["low"])
        # Strict on at least one side, deterministic on equal-price plateaus.
        if high == max(float(c["high"]) for c in window) and any(
            high > float(c["high"]) for c in window if c is not candles[i]
        ):
            pivots.append({"kind": "high", "index": i, "price": high,
                           "confirmed_at": i + right})
        if low == min(float(c["low"]) for c in window) and any(
            low < float(c["low"]) for c in window if c is not candles[i]
        ):
            pivots.append({"kind": "low", "index": i, "price": low,
                           "confirmed_at": i + right})
    return sorted(pivots, key=lambda p: (p["confirmed_at"], p["index"], p["kind"]))


def support_resistance_zones(
    pivots: Sequence[Mapping[str, Any]], *, tolerance: float
) -> list[dict[str, Any]]:
    """Cluster confirmed pivots into price zones; tolerance is an absolute price."""
    if not isfinite(tolerance) or tolerance <= 0:
        raise ValueError("tolerance must be positive and finite")
    zones: list[dict[str, Any]] = []
    for pivot in sorted(pivots, key=lambda p: float(p["price"])):
        price = float(pivot["price"])
        if not isfinite(price):
            raise ValueError("pivot price must be finite")
        match = next((z for z in zones if abs(price - z["center"]) <= tolerance), None)
        if match is None:
            zones.append({"center": price, "low": price, "high": price,
                          "touches": 1, "kinds": [str(pivot["kind"])]})
        else:
            match["low"] = min(match["low"], price)
            match["high"] = max(match["high"], price)
            match["touches"] += 1
            match["center"] = (match["center"] * (match["touches"] - 1) + price) / match["touches"]
            match["kinds"].append(str(pivot["kind"]))
    return sorted(zones, key=lambda z: (-z["touches"], z["center"]))


def detect_double_patterns(
    pivots: Sequence[Mapping[str, Any]], *, tolerance: float
) -> list[dict[str, Any]]:
    """Find candidate double tops/bottoms from consecutive same-kind pivots."""
    if tolerance <= 0 or not isfinite(tolerance):
        raise ValueError("tolerance must be positive and finite")
    same = [p for p in pivots if p.get("kind") in ("high", "low")]
    patterns: list[dict[str, Any]] = []
    for first, second in zip(same, same[1:]):
        if first["kind"] != second["kind"] or second["index"] <= first["index"]:
            continue
        a, b = float(first["price"]), float(second["price"])
        difference = abs(a - b)
        if difference <= tolerance:
            patterns.append({
                "pattern": "double_top_candidate" if first["kind"] == "high" else "double_bottom_candidate",
                "first_index": int(first["index"]), "second_index": int(second["index"]),
                "level": (a + b) / 2, "price_difference": difference,
                "confirmed_at": int(second["confirmed_at"]),
                "status": "candidate_waiting_for_neckline_break",
            })
    return patterns


def detect_fair_value_gaps(
    candles: Sequence[Mapping[str, Any]], *, min_gap: float = 0.0
) -> list[dict[str, Any]]:
    """Detect three-candle non-overlap gaps; these are OHLC proxies, not order-book data."""
    _validate(candles)
    if min_gap < 0 or not isfinite(min_gap):
        raise ValueError("min_gap must be finite and non-negative")
    gaps: list[dict[str, Any]] = []
    for i in range(2, len(candles)):
        first, third = candles[i-2], candles[i]
        if float(third["low"]) - float(first["high"]) > min_gap:
            gaps.append({"kind": "bullish_fvg", "from_index": i-2, "to_index": i,
                         "low": float(first["high"]), "high": float(third["low"]),
                         "detected_at": i})
        elif float(first["low"]) - float(third["high"]) > min_gap:
            gaps.append({"kind": "bearish_fvg", "from_index": i-2, "to_index": i,
                         "low": float(third["high"]), "high": float(first["low"]),
                         "detected_at": i})
    return gaps


def detect_liquidity_sweeps(
    candles: Sequence[Mapping[str, Any]], *, lookback: int = 20,
    tolerance: float = 0.0
) -> list[dict[str, Any]]:
    """Flag wick-through-and-close-back events against prior rolling extremes."""
    _validate(candles)
    if lookback < 2 or tolerance < 0 or not isfinite(tolerance):
        raise ValueError("invalid lookback or tolerance")
    events: list[dict[str, Any]] = []
    for i in range(lookback, len(candles)):
        prior = candles[i-lookback:i]
        prior_high = max(float(c["high"]) for c in prior)
        prior_low = min(float(c["low"]) for c in prior)
        current = candles[i]
        high, low, close = map(float, (current["high"], current["low"], current["close"]))
        if high > prior_high + tolerance and close < prior_high:
            events.append({"kind": "buy_side_sweep_candidate", "index": i,
                           "level": prior_high, "wick_extreme": high})
        if low < prior_low - tolerance and close > prior_low:
            events.append({"kind": "sell_side_sweep_candidate", "index": i,
                           "level": prior_low, "wick_extreme": low})
    return events
