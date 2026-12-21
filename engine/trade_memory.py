"""Auditable, conservative memory for completed paper-trade outcomes.

Feature values must be normalized to [0, 1] by the caller using information
available at decision time. This module never places orders or claims prediction.
"""
from __future__ import annotations

import json
from dataclasses import dataclass
from math import isfinite, sqrt
from typing import Mapping


@dataclass(frozen=True)
class Outcome:
    features: dict[str, float]
    realized_r: float
    setup_id: str

    def validate(self) -> None:
        if not self.setup_id:
            raise ValueError("setup_id is required")
        if not isfinite(self.realized_r):
            raise ValueError("realized_r must be finite")
        if not self.features:
            raise ValueError("features cannot be empty")
        for key, value in self.features.items():
            if not key or not isfinite(value) or not 0.0 <= value <= 1.0:
                raise ValueError("feature values must be finite and normalized to [0, 1]")


@dataclass(frozen=True)
class MemoryAssessment:
    status: str
    neighbors: int
    wins: int
    losses: int
    win_rate: float | None
    average_r: float | None
    similar_setup_ids: tuple[str, ...]
    explanation: str


class TradeMemory:
    """In-memory pattern store; serialize to private user storage, never the repo."""

    def __init__(self, outcomes: list[Outcome] | None = None) -> None:
        self._outcomes: list[Outcome] = []
        for outcome in outcomes or []:
            outcome.validate()
            self._outcomes.append(outcome)

    @property
    def outcomes(self) -> tuple[Outcome, ...]:
        return tuple(self._outcomes)

    def add(self, outcome: Outcome) -> None:
        outcome.validate()
        if any(item.setup_id == outcome.setup_id for item in self._outcomes):
            raise ValueError("setup_id already exists")
        self._outcomes.append(outcome)

    @staticmethod
    def _distance(left: Mapping[str, float], right: Mapping[str, float]) -> float:
        # Partial feature overlap can create misleadingly close matches.
        if set(left) != set(right):
            return float("inf")
        keys = sorted(left)
        if not keys:
            return float("inf")
        return sqrt(sum((left[key] - right[key]) ** 2 for key in keys) / len(keys))

    def assess(
        self,
        features: Mapping[str, float],
        *,
        k: int = 10,
        min_samples: int = 8,
        max_distance: float = 0.20,
        loss_rate_to_block: float = 0.75,
    ) -> MemoryAssessment:
        if k < 1 or min_samples < 2:
            raise ValueError("k must be positive and min_samples at least 2")
        if not 0.5 <= loss_rate_to_block <= 1.0:
            raise ValueError("loss_rate_to_block must be between 0.5 and 1")
        candidate = dict(features)
        if not candidate or any(not key or not isfinite(v) or not 0 <= v <= 1
                                 for key, v in candidate.items()):
            raise ValueError("candidate features must be normalized to [0, 1]")

        ranked = sorted(
            ((self._distance(candidate, item.features), item)
             for item in self._outcomes),
            key=lambda pair: pair[0],
        )
        neighbors = [(distance, item) for distance, item in ranked
                     if distance <= max_distance][:k]
        count = len(neighbors)
        if count < min_samples:
            return MemoryAssessment(
                "INSUFFICIENT", count, 0, 0, None, None,
                tuple(item.setup_id for _, item in neighbors),
                "Not enough sufficiently similar completed setups; memory does not alter the decision.",
            )

        wins = sum(item.realized_r > 0 for _, item in neighbors)
        losses = count - wins
        win_rate = wins / count
        average_r = sum(item.realized_r for _, item in neighbors) / count
        if losses / count >= loss_rate_to_block and average_r < 0:
            status = "BLOCK"
            explanation = "Repeated similar setups have a materially negative record; reject or require fresh independent confirmation."
        elif wins / count >= 0.65 and average_r > 0:
            status = "SUPPORT"
            explanation = "Similar setups have a positive historical record; this is supporting evidence, not a guarantee."
        else:
            status = "CAUTION"
            explanation = "Similar outcomes are mixed or weak; reduce confidence and require stronger independent evidence."
        return MemoryAssessment(
            status, count, wins, losses, round(win_rate, 3), round(average_r, 3),
            tuple(item.setup_id for _, item in neighbors), explanation,
        )

    def to_json(self) -> str:
        payload = [{"setup_id": item.setup_id, "realized_r": item.realized_r,
                    "features": item.features} for item in self._outcomes]
        return json.dumps(payload, sort_keys=True, separators=(",", ":"))

    @classmethod
    def from_json(cls, raw: str) -> "TradeMemory":
        data = json.loads(raw)
        if not isinstance(data, list):
            raise ValueError("trade memory must be a JSON list")
        outcomes = [Outcome(dict(row["features"]), float(row["realized_r"]),
                            str(row["setup_id"])) for row in data]
        return cls(outcomes)
