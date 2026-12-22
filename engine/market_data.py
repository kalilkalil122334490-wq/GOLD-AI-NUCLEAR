"""Trust-boundary validation for externally supplied XAUUSD market data.

This module does not connect to a broker. A future MT5 adapter must convert
broker messages into these typed records and call validate_snapshot before
publishing candles or quotes to analysis clients.
"""
from __future__ import annotations

from dataclasses import dataclass
from math import isfinite
from typing import Sequence

from .analysis import Candle

TIMEFRAME_SECONDS = {
    "M1": 60,
    "M5": 300,
    "M15": 900,
    "M30": 1_800,
    "H1": 3_600,
    "H4": 14_400,
    "D1": 86_400,
}


class MarketDataError(ValueError):
    """Raised when a market snapshot is unsafe for analysis."""


@dataclass(frozen=True)
class Quote:
    symbol: str
    bid: float
    ask: float
    timestamp: int
    source: str


@dataclass(frozen=True)
class MarketSnapshot:
    symbol: str
    timeframe: str
    source: str
    received_at: int
    candles: Sequence[Candle]
    quote: Quote


def validate_snapshot(
    snapshot: MarketSnapshot,
    *,
    now_timestamp: int,
    max_quote_age_seconds: int = 15,
    max_candle_age_bars: int = 2,
    max_spread: float | None = None,
) -> None:
    """Validate provenance, chronology, timeframe alignment and freshness.

    Candle timestamps are expected to be timeframe opening timestamps.
    The latest candle may still be forming. This function deliberately rejects
    stale or ambiguous data instead of trying to repair or synthesize it.
    """
    if now_timestamp <= 0 or max_quote_age_seconds <= 0 or max_candle_age_bars < 1:
        raise MarketDataError("Validation time and age limits must be positive.")
    symbol = snapshot.symbol.strip().upper()
    if symbol not in {"XAUUSD", "GOLD"}:
        raise MarketDataError("Only an explicitly mapped XAUUSD/GOLD symbol is accepted.")
    if not snapshot.source.strip():
        raise MarketDataError("Market data source is missing.")
    source_identity = snapshot.source.casefold()
    if any(marker in source_identity for marker in ("gc=f", "comex", "gold futures", "futures proxy")):
        raise MarketDataError("A gold-futures proxy cannot be relabeled as spot XAUUSD.")
    if snapshot.received_at <= 0 or snapshot.received_at > now_timestamp:
        raise MarketDataError("Snapshot receive time is invalid or in the future.")
    timeframe = snapshot.timeframe.strip().upper()
    seconds = TIMEFRAME_SECONDS.get(timeframe)
    if seconds is None:
        raise MarketDataError("Unsupported timeframe.")
    if not snapshot.candles:
        raise MarketDataError("No candles were supplied.")

    previous_timestamp = 0
    for candle in snapshot.candles:
        try:
            candle.validate()
        except (ValueError, TypeError, AttributeError) as exc:
            raise MarketDataError(f"Invalid OHLC candle: {exc}") from exc
        if candle.timestamp <= previous_timestamp:
            raise MarketDataError("Candle timestamps must be strictly increasing.")
        if candle.timestamp % seconds != 0:
            raise MarketDataError("Candle timestamp is not aligned to its timeframe.")
        if candle.timestamp > now_timestamp:
            raise MarketDataError("A candle is timestamped in the future.")
        previous_timestamp = candle.timestamp

    latest_age = now_timestamp - snapshot.candles[-1].timestamp
    if latest_age > seconds * max_candle_age_bars:
        raise MarketDataError("Latest candle is stale.")

    quote = snapshot.quote
    if quote.symbol.strip().upper() != symbol:
        raise MarketDataError("Quote symbol does not match candle symbol.")
    if not quote.source.strip():
        raise MarketDataError("Quote source is missing.")
    if not all(isfinite(value) for value in (quote.bid, quote.ask)):
        raise MarketDataError("Bid and ask must be finite numbers.")
    if quote.bid <= 0 or quote.ask < quote.bid:
        raise MarketDataError("Bid/ask quote is invalid.")
    if quote.timestamp <= 0 or quote.timestamp > now_timestamp:
        raise MarketDataError("Quote timestamp is invalid or in the future.")
    if now_timestamp - quote.timestamp > max_quote_age_seconds:
        raise MarketDataError("Bid/ask quote is stale.")
    if max_spread is not None:
        if not isfinite(max_spread) or max_spread < 0:
            raise MarketDataError("Maximum spread must be a finite non-negative number.")
        if quote.ask - quote.bid > max_spread:
            raise MarketDataError("Current spread exceeds the configured maximum.")
