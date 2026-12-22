"""Live Biquote smoke check for CI; never prints a fabricated fallback price."""
from __future__ import annotations

import sys
from pathlib import Path
import time

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from engine.biquote import BiquoteClient, INTERVALS
from engine.market_data import MarketDataError, validate_snapshot


def main() -> None:
    client = BiquoteClient(timeout=12)
    quote = client.quote()
    now = int(time.time())
    if now - quote.timestamp > 300 or quote.timestamp > now:
        raise SystemExit("FAIL: XAUUSD quote is stale or timestamped in the future.")
    if quote.bid <= 0 or quote.ask < quote.bid:
        raise SystemExit("FAIL: invalid XAUUSD bid/ask.")
    print(f"QUOTE OK source={quote.source} spread={quote.ask - quote.bid:.3f}")

    for timeframe in INTERVALS:
        snapshot = client.snapshot(timeframe, limit=50)
        try:
            validate_snapshot(
                snapshot,
                now_timestamp=int(time.time()),
                max_quote_age_seconds=300,
                max_candle_age_bars=2,
            )
        except MarketDataError as exc:
            raise SystemExit(f"FAIL: {timeframe} snapshot rejected: {exc}") from exc
        print(f"{timeframe} OK candles={len(snapshot.candles)} latest={snapshot.candles[-1].timestamp}")

    print("PASS: XAUUSD quote and all seven timeframe feeds are usable.")


if __name__ == "__main__":
    main()
