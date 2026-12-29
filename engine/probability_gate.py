"""Evidence-based probability gate for GOLD AI NUCLEAR.

The module never converts analyst agreement directly into win probability.
It estimates a conservative historical hit rate from completed, comparable
outcomes and requires a Wilson lower confidence bound >= the configured
threshold. Insufficient evidence always returns WAIT.
"""
from __future__ import annotations

from math import sqrt
from typing import Iterable, Mapping, Any


def wilson_lower_bound(wins: int, total: int, z: float = 1.96) -> float:
    if total <= 0 or wins < 0 or wins > total or z <= 0:
        raise ValueError("invalid binomial sample or z")
    p = wins / total
    z2 = z * z
    denominator = 1 + z2 / total
    center = p + z2 / (2 * total)
    margin = z * sqrt((p * (1 - p) + z2 / (4 * total)) / total)
    return max(0.0, (center - margin) / denominator)


def evaluate_trade_probability(
    outcomes: Iterable[Mapping[str, Any]],
    *,
    strategy_key: str,
    minimum_samples: int = 50,
    threshold: float = 0.80,
    z: float = 1.96,
) -> dict[str, Any]:
    """Evaluate only completed, same-strategy outcomes (win=True/False)."""
    if not strategy_key:
        raise ValueError("strategy_key is required")
    if minimum_samples < 1 or not 0 < threshold < 1:
        raise ValueError("invalid minimum_samples or threshold")
    comparable = [
        row for row in outcomes
        if row.get("strategy_key") == strategy_key
        and row.get("status") == "completed"
        and isinstance(row.get("win"), bool)
    ]
    total = len(comparable)
    wins = sum(1 for row in comparable if row["win"] is True)
    raw_rate = wins / total if total else None
    lower = wilson_lower_bound(wins, total, z) if total else None
    accepted = total >= minimum_samples and lower is not None and lower >= threshold
    return {
        "decision": "ELIGIBLE" if accepted else "WAIT",
        "estimated_win_rate": raw_rate,
        "confidence_lower_bound": lower,
        "wins": wins,
        "losses": total - wins,
        "samples": total,
        "minimum_samples": minimum_samples,
        "required_lower_bound": threshold,
        "strategy_key": strategy_key,
        "reason": (
            "historical_lower_bound_meets_threshold"
            if accepted else
            "insufficient_comparable_history_or_lower_bound_below_threshold"
        ),
        "not_a_guarantee": True,
    }
