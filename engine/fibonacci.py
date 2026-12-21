"""Fibonacci retracement and extension levels from confirmed swing anchors.

Prices are returned as context levels only; they are not trade triggers.
"""
from __future__ import annotations

from math import isfinite
from typing import Mapping

RETRACEMENTS = (0.0, 23.6, 38.2, 50.0, 61.8, 78.6, 100.0)
DEFAULT_EXTENSIONS = (127.2, 161.8, 261.8)


def fibonacci_levels(
    swing_low: float,
    swing_high: float,
    *,
    direction: str = "up",
    extensions: tuple[float, ...] = DEFAULT_EXTENSIONS,
) -> dict[str, Mapping[float, float]]:
    """Calculate levels from confirmed low/high anchors.

    For an up leg, retracements descend from the high; for a down leg,
    retracements rise from the low. Extensions project beyond the impulse end.
    """
    values = (swing_low, swing_high, *extensions)
    if not all(isfinite(value) for value in values):
        raise ValueError("Fibonacci inputs must be finite")
    if swing_high <= swing_low:
        raise ValueError("swing_high must be greater than swing_low")
    if direction not in ("up", "down"):
        raise ValueError("direction must be 'up' or 'down'")
    if any(level <= 100 for level in extensions):
        raise ValueError("extension ratios must be greater than 100")

    span = swing_high - swing_low
    if direction == "up":
        retracements = {ratio: swing_high - span * ratio / 100 for ratio in RETRACEMENTS}
        projected = {ratio: swing_low + span * ratio / 100 for ratio in extensions}
    else:
        retracements = {ratio: swing_low + span * ratio / 100 for ratio in RETRACEMENTS}
        projected = {ratio: swing_high - span * ratio / 100 for ratio in extensions}
    return {"retracements": retracements, "extensions": projected}
