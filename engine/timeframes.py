"""Deterministic OHLC aggregation across supported market timeframes.

Input candle timestamps are UTC epoch seconds marking candle openings.
Only fully populated target-timeframe candles are returned. Partial buckets
and buckets with missing source candles are omitted rather than fabricated.
"""
from __future__ import annotations

from collections import defaultdict
from typing import Sequence

from .analysis import Candle
from .market_data import TIMEFRAME_SECONDS, MarketDataError


def aggregate_candles(
    candles: Sequence[Candle],
    *,
    source_timeframe: str,
    target_timeframe: str,
) -> list[Candle]:
    """Aggregate smaller candles into complete larger candles.

    Source candles must be strictly chronological and aligned. A target bucket
    is emitted only when every expected source candle is present exactly once.
    This avoids turning partial history or feed gaps into misleading OHLC bars.
    """
    source = source_timeframe.strip().upper()
    target = target_timeframe.strip().upper()
    source_seconds = TIMEFRAME_SECONDS.get(source)
    target_seconds = TIMEFRAME_SECONDS.get(target)
    if source_seconds is None or target_seconds is None:
        raise MarketDataError("Unsupported source or target timeframe.")
    if source_seconds > target_seconds or target_seconds % source_seconds:
        raise MarketDataError("Target timeframe must be an integer multiple of source timeframe.")
    if not candles:
        return []

    expected = target_seconds // source_seconds
    buckets: dict[int, list[Candle]] = defaultdict(list)
    previous_timestamp = 0
    for candle in candles:
        try:
            candle.validate()
        except (ValueError, TypeError, AttributeError) as exc:
            raise MarketDataError(f"Invalid source candle: {exc}") from exc
        if candle.timestamp <= previous_timestamp:
            raise MarketDataError("Source candles must be strictly chronological.")
        if candle.timestamp % source_seconds:
            raise MarketDataError("Source candle timestamp is not aligned to its timeframe.")
        previous_timestamp = candle.timestamp
        bucket_start = (candle.timestamp // target_seconds) * target_seconds
        buckets[bucket_start].append(candle)

    result: list[Candle] = []
    for bucket_start in sorted(buckets):
        members = buckets[bucket_start]
        if len(members) != expected:
            continue
        # Count alone is insufficient: verify every expected opening timestamp.
        expected_times = range(bucket_start, bucket_start + target_seconds, source_seconds)
        if [item.timestamp for item in members] != list(expected_times):
            continue
        result.append(Candle(
            timestamp=bucket_start,
            open=members[0].open,
            high=max(item.high for item in members),
            low=min(item.low for item in members),
            close=members[-1].close,
            volume=sum(item.volume for item in members),
        ))
    return result
