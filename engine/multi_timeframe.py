"""Strict multi-timeframe XAUUSD consensus.

Requires complete, chronological candle sets for M1..D1. Missing or invalid
frames cause WAIT; no synthetic candles or carry-forward signals are allowed.
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import Mapping, Sequence

from .analysis import Candle
from .analyst_council import CouncilResult, analyze_council
from .market_data import TIMEFRAME_SECONDS

REQUIRED_FRAMES = ("M1", "M5", "M15", "M30", "H1", "H4", "D1")
FRAME_WEIGHTS = {"M1": 0.5, "M5": 0.75, "M15": 1.0, "M30": 1.15,
                 "H1": 1.35, "H4": 1.6, "D1": 1.8}


@dataclass(frozen=True)
class FrameAssessment:
    timeframe: str
    direction: str
    confidence: float
    buy_weight: float
    sell_weight: float
    neutral_analysts: int
    candle_count: int
    reasons: tuple[str, ...]
    warnings: tuple[str, ...]


@dataclass(frozen=True)
class MultiTimeframeResult:
    direction: str
    confidence: float
    agreement: str
    buy_weight: float
    sell_weight: float
    frames: tuple[FrameAssessment, ...]
    warnings: tuple[str, ...]


def analyze_multi_timeframe(
    candles_by_frame: Mapping[str, Sequence[Candle]],
    *,
    min_frame_candles: int = 60,
    min_confidence: float = 0.62,
) -> MultiTimeframeResult:
    """Analyze all seven requested frames and combine independent frame scores."""
    normalized = {str(k).upper(): v for k, v in candles_by_frame.items()}
    missing = [frame for frame in REQUIRED_FRAMES if frame not in normalized]
    if missing:
        return MultiTimeframeResult(
            "WAIT", 0.0, "INCOMPLETE", 0.0, 0.0, (),
            ("بيانات الأطر التالية مفقودة: " + ", ".join(missing),),
        )

    assessments: list[FrameAssessment] = []
    buy = sell = 0.0
    for frame in REQUIRED_FRAMES:
        bars = list(normalized[frame])
        if len(bars) < min_frame_candles:
            return MultiTimeframeResult(
                "WAIT", 0.0, "INCOMPLETE", 0.0, 0.0, tuple(assessments),
                (f"{frame}: عدد الشموع {len(bars)} أقل من الحد {min_frame_candles}.",),
            )
        seconds = TIMEFRAME_SECONDS[frame]
        if any(b.timestamp <= a.timestamp for a, b in zip(bars, bars[1:])):
            return MultiTimeframeResult("WAIT", 0.0, "INVALID", 0.0, 0.0,
                                        tuple(assessments), (f"{frame}: ترتيب زمني غير صحيح.",))
        if any(b.timestamp % seconds != 0 for b in bars):
            return MultiTimeframeResult("WAIT", 0.0, "INVALID", 0.0, 0.0,
                                        tuple(assessments), (f"{frame}: توقيت الشموع غير متوافق مع الإطار.",))
        try:
            result: CouncilResult = analyze_council(
                bars, timeframe=frame, min_confidence=min_confidence
            )
        except (ValueError, TypeError) as exc:
            return MultiTimeframeResult("WAIT", 0.0, "INVALID", 0.0, 0.0,
                                        tuple(assessments), (f"{frame}: بيانات غير صالحة: {exc}",))
        weight = FRAME_WEIGHTS[frame]
        if result.direction == "BUY":
            buy += result.confidence * weight
        elif result.direction == "SELL":
            sell += result.confidence * weight
        assessments.append(FrameAssessment(
            frame, result.direction, result.confidence, result.buy_weight,
            result.sell_weight, result.neutral_count, len(bars),
            result.reasons, result.warnings,
        ))

    active = buy + sell
    confidence = max(buy, sell) / active if active else 0.0
    bullish = sum(a.direction == "BUY" for a in assessments)
    bearish = sum(a.direction == "SELL" for a in assessments)
    neutral = len(REQUIRED_FRAMES) - bullish - bearish
    direction = "WAIT"
    warnings: list[str] = []
    if active == 0:
        warnings.append("لا توجد أدلة اتجاهية كافية عبر الأطر.")
    elif confidence >= min_confidence and abs(buy - sell) / active >= 0.30:
        direction = "BUY" if buy > sell else "SELL"
    else:
        warnings.append("التوافق بين الأطر غير كافٍ أو توجد إشارات متعارضة.")
    if neutral:
        warnings.append(f"{neutral} أطر لم تعطِ اتجاهاً واضحاً.")
    agreement = f"{bullish} صاعد / {bearish} هابط / {neutral} محايد"
    return MultiTimeframeResult(direction, round(confidence, 3), agreement,
                                round(buy, 3), round(sell, 3),
                                tuple(assessments), tuple(warnings))
