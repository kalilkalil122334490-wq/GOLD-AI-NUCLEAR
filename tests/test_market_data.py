import unittest

from engine.analysis import Candle
from engine.market_data import MarketDataError, MarketSnapshot, Quote, validate_snapshot


NOW = 1_800_000_060


def make_snapshot(*, candles=None, quote=None, source="OANDA reference feed"):
    return MarketSnapshot(
        symbol="XAUUSD",
        timeframe="M1",
        source=source,
        received_at=NOW,
        candles=candles or [
            Candle(NOW - 120, 2000.0, 2001.0, 1999.0, 2000.5, 120),
            Candle(NOW - 60, 2000.5, 2002.0, 2000.0, 2001.5, 140),
        ],
        quote=quote or Quote("XAUUSD", 2001.4, 2001.6, NOW, "OANDA reference feed"),
    )


class MarketDataValidationTests(unittest.TestCase):
    def test_accepts_fresh_aligned_snapshot(self):
        validate_snapshot(make_snapshot(), now_timestamp=NOW)

    def test_rejects_missing_source(self):
        with self.assertRaisesRegex(MarketDataError, "source"):
            validate_snapshot(make_snapshot(source=" "), now_timestamp=NOW)

    def test_rejects_futures_proxy_mislabeled_as_spot(self):
        with self.assertRaisesRegex(MarketDataError, "futures proxy"):
            validate_snapshot(
                make_snapshot(source="Yahoo Finance GC=F COMEX gold futures proxy"),
                now_timestamp=NOW,
            )

    def test_rejects_stale_quote(self):
        quote = Quote("XAUUSD", 2001.4, 2001.6, NOW - 30, "OANDA reference feed")
        with self.assertRaisesRegex(MarketDataError, "stale"):
            validate_snapshot(make_snapshot(quote=quote), now_timestamp=NOW)

    def test_rejects_future_quote(self):
        quote = Quote("XAUUSD", 2001.4, 2001.6, NOW + 1, "OANDA reference feed")
        with self.assertRaisesRegex(MarketDataError, "future"):
            validate_snapshot(make_snapshot(quote=quote), now_timestamp=NOW)

    def test_rejects_mismatched_quote_symbol(self):
        quote = Quote("EURUSD", 1.0, 1.1, NOW, "OANDA reference feed")
        with self.assertRaisesRegex(MarketDataError, "does not match"):
            validate_snapshot(make_snapshot(quote=quote), now_timestamp=NOW)

    def test_rejects_unaligned_candle_timestamp(self):
        candles = [Candle(NOW - 119, 2000, 2001, 1999, 2000.5, 100)]
        with self.assertRaisesRegex(MarketDataError, "aligned"):
            validate_snapshot(make_snapshot(candles=candles), now_timestamp=NOW)

    def test_rejects_out_of_order_candles(self):
        candles = [
            Candle(NOW - 60, 2000, 2001, 1999, 2000.5, 100),
            Candle(NOW - 120, 2000, 2001, 1999, 2000.5, 100),
        ]
        with self.assertRaisesRegex(MarketDataError, "increasing"):
            validate_snapshot(make_snapshot(candles=candles), now_timestamp=NOW)

    def test_rejects_stale_candles(self):
        candles = [Candle(NOW - 300, 2000, 2001, 1999, 2000.5, 100)]
        with self.assertRaisesRegex(MarketDataError, "stale"):
            validate_snapshot(make_snapshot(candles=candles), now_timestamp=NOW)

    def test_accepts_daily_timeframe_snapshot(self):
        snapshot = MarketSnapshot(
            symbol="XAUUSD",
            timeframe="D1",
            source="OANDA reference feed",
            received_at=NOW,
            candles=[Candle(1_799_971_200, 2000.0, 2010.0, 1990.0, 2005.0, 0)],
            quote=Quote("XAUUSD", 2004.9, 2005.1, NOW, "OANDA reference feed"),
        )
        validate_snapshot(snapshot, now_timestamp=NOW)

    def test_rejects_excessive_spread(self):
        with self.assertRaisesRegex(MarketDataError, "spread"):
            validate_snapshot(make_snapshot(), now_timestamp=NOW, max_spread=0.1)


if __name__ == "__main__":
    unittest.main()
