"""Biquote public XAUUSD market-data adapter.

Uses the documented no-key REST endpoints. Prices remain indicative feed data,
not a JustMarkets execution quote. The caller must validate freshness before
using a snapshot for analysis.
"""
from __future__ import annotations

import json
import time
from datetime import datetime, timezone
from math import isfinite
from urllib.parse import urlencode
from urllib.request import Request, urlopen

from .analysis import Candle
from .market_data import MarketSnapshot, Quote, TIMEFRAME_SECONDS

BASE_URL = "https://biquote.io"
INTERVALS = {
    "M1": "1m", "M5": "5m", "M15": "15m", "M30": "30m",
    "H1": "1h", "H4": "4h", "D1": "1d",
}


class BiquoteError(RuntimeError):
    """Raised when Biquote returns an unusable response."""


def _epoch(value: object) -> int:
    if isinstance(value, (int, float)):
        return int(value / 1000) if value > 10_000_000_000 else int(value)
    if isinstance(value, str):
        try:
            return int(datetime.fromisoformat(value.replace("Z", "+00:00")).timestamp())
        except ValueError as exc:
            raise BiquoteError(f"Unrecognized timestamp: {value!r}") from exc
    raise BiquoteError("Missing or invalid timestamp.")


class BiquoteClient:
    def __init__(self, timeout: float = 8.0):
        if timeout <= 0:
            raise ValueError("timeout must be positive")
        self.timeout = timeout

    def _get_json(self, path: str, params: dict | None = None) -> dict:
        query = f"?{urlencode(params)}" if params else ""
        request = Request(
            f"{BASE_URL}{path}{query}",
            headers={"Accept": "application/json", "User-Agent": "GOLD-AI-NUCLEAR/0.2"},
        )
        try:
            with urlopen(request, timeout=self.timeout) as response:
                payload = json.loads(response.read().decode("utf-8"))
        except Exception as exc:
            raise BiquoteError(f"Biquote request failed for {path}: {exc}") from exc
        if not isinstance(payload, dict):
            raise BiquoteError(f"Unexpected JSON response for {path}.")
        return payload

    def quote(self) -> Quote:
        payload = self._get_json("/api/XAUUSD", {"allowStale": "false"})
        try:
            quote = Quote(
                symbol=str(payload["symbol"]),
                bid=float(payload["bid"]),
                ask=float(payload["ask"]),
                timestamp=_epoch(payload["timestamp"]),
                source=str(payload["source"]).strip(),
            )
        except (KeyError, TypeError, ValueError) as exc:
            raise BiquoteError(f"Quote response is missing required fields: {exc}") from exc
        if not quote.source:
            raise BiquoteError("Quote response does not identify its upstream source.")
        if not all(isfinite(v) for v in (quote.bid, quote.ask)):
            raise BiquoteError("Quote contains a non-finite bid/ask.")
        return quote

    def candles(self, timeframe: str, limit: int = 300) -> list[Candle]:
        key = timeframe.strip().upper()
        if key not in INTERVALS or key not in TIMEFRAME_SECONDS:
            raise ValueError(f"Unsupported timeframe: {timeframe}")
        if not 1 <= limit <= 1000:
            raise ValueError("limit must be between 1 and 1000")
        payload = self._get_json(
            "/api/XAUUSD/ohlc", {"interval": INTERVALS[key], "limit": limit}
        )
        bars = payload.get("bars")
        if not isinstance(bars, list) or not bars:
            raise BiquoteError(f"No {key} OHLC bars returned.")
        result: list[Candle] = []
        try:
            for bar in bars:
                result.append(Candle(
                    timestamp=_epoch(bar.get("openTime", bar.get("timestamp"))),
                    open=float(bar["open"]),
                    high=float(bar["high"]),
                    low=float(bar["low"]),
                    close=float(bar["close"]),
                    volume=float(bar.get("tickVolume", bar.get("volume", 0)) or 0),
                ))
        except (KeyError, TypeError, ValueError) as exc:
            raise BiquoteError(f"Malformed {key} candle response: {exc}") from exc
        result.sort(key=lambda candle: candle.timestamp)
        seconds = TIMEFRAME_SECONDS[key]
        previous = 0
        for candle in result:
            try:
                candle.validate()
            except (ValueError, TypeError) as exc:
                raise BiquoteError(f"Invalid {key} OHLC candle: {exc}") from exc
            if candle.timestamp <= previous:
                raise BiquoteError(f"{key} candles contain duplicate timestamps.")
            if candle.timestamp % seconds:
                raise BiquoteError(f"{key} candle timestamp is not aligned to its timeframe.")
            previous = candle.timestamp
        return result

    def snapshot(self, timeframe: str, limit: int = 300) -> MarketSnapshot:
        quote = self.quote()
        candles = self.candles(timeframe, limit)
        return MarketSnapshot(
            symbol="XAUUSD",
            timeframe=timeframe.strip().upper(),
            source=quote.source,
            received_at=int(time.time()),
            candles=candles,
            quote=quote,
        )
