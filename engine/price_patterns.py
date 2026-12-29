"""Conservative OHLC-pivot pattern candidates.

Patterns are annotations only. They remain candidates until a separate,
closed-candle breakout check confirms the neckline or boundary break.
"""
from __future__ import annotations

from math import isfinite
from typing import Any, Mapping, Sequence


def _ordered_pivots(pivots: Sequence[Mapping[str, Any]]) -> list[Mapping[str, Any]]:
    result = sorted(pivots, key=lambda p: int(p["index"]))
    for p in result:
        if p.get("kind") not in ("high", "low"):
            raise ValueError("pivot kind must be high or low")
        if not isfinite(float(p["price"])):
            raise ValueError("pivot price must be finite")
    return result


def detect_head_and_shoulders(
    pivots: Sequence[Mapping[str, Any]], *, shoulder_tolerance: float
) -> list[dict[str, Any]]:
    """Detect regular/inverse H&S candidates from five alternating pivots."""
    if not isfinite(shoulder_tolerance) or shoulder_tolerance <= 0:
        raise ValueError("shoulder_tolerance must be positive and finite")
    ps = _ordered_pivots(pivots)
    found: list[dict[str, Any]] = []
    for i in range(len(ps) - 4):
        a, b, c, d, e = ps[i:i + 5]
        kinds = [p["kind"] for p in (a, b, c, d, e)]
        prices = [float(p["price"]) for p in (a, b, c, d, e)]
        if kinds == ["high", "low", "high", "low", "high"]:
            shoulders = abs(prices[0] - prices[4])
            if prices[2] > max(prices[0], prices[4]) and shoulders <= shoulder_tolerance:
                found.append({
                    "pattern": "head_and_shoulders_candidate",
                    "pivot_indices": [int(p["index"]) for p in (a, b, c, d, e)],
                    "head_price": prices[2],
                    "shoulder_difference": shoulders,
                    "neckline_points": [prices[1], prices[3]],
                    "confirmed_at": int(e.get("confirmed_at", e["index"])),
                    "status": "candidate_waiting_for_neckline_break",
                })
        elif kinds == ["low", "high", "low", "high", "low"]:
            shoulders = abs(prices[0] - prices[4])
            if prices[2] < min(prices[0], prices[4]) and shoulders <= shoulder_tolerance:
                found.append({
                    "pattern": "inverse_head_and_shoulders_candidate",
                    "pivot_indices": [int(p["index"]) for p in (a, b, c, d, e)],
                    "head_price": prices[2],
                    "shoulder_difference": shoulders,
                    "neckline_points": [prices[1], prices[3]],
                    "confirmed_at": int(e.get("confirmed_at", e["index"])),
                    "status": "candidate_waiting_for_neckline_break",
                })
    return found


def detect_triangles(
    pivots: Sequence[Mapping[str, Any]], *, tolerance: float
) -> list[dict[str, Any]]:
    """Classify four-pivot converging triangle candidates; no breakout assumed."""
    if not isfinite(tolerance) or tolerance <= 0:
        raise ValueError("tolerance must be positive and finite")
    ps = _ordered_pivots(pivots)
    found: list[dict[str, Any]] = []
    for i in range(len(ps) - 3):
        a, b, c, d = ps[i:i + 4]
        if [p["kind"] for p in (a, b, c, d)] != ["high", "low", "high", "low"]:
            continue
        h1, l1, h2, l2 = (float(p["price"]) for p in (a, b, c, d))
        upper_falls = h2 < h1 - tolerance
        lower_rises = l2 > l1 + tolerance
        upper_flat = abs(h2 - h1) <= tolerance
        lower_flat = abs(l2 - l1) <= tolerance
        pattern = None
        if upper_falls and lower_rises:
            pattern = "symmetrical_triangle_candidate"
        elif upper_flat and lower_rises:
            pattern = "ascending_triangle_candidate"
        elif upper_falls and lower_flat:
            pattern = "descending_triangle_candidate"
        if pattern:
            found.append({
                "pattern": pattern,
                "pivot_indices": [int(p["index"]) for p in (a, b, c, d)],
                "upper_points": [h1, h2],
                "lower_points": [l1, l2],
                "confirmed_at": int(d.get("confirmed_at", d["index"])),
                "status": "candidate_waiting_for_closed_candle_breakout",
            })
    return found
