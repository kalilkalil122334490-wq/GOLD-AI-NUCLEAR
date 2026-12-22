import unittest

from engine.analysis import Candle
from engine.market_data import MarketDataError
from engine.timeframes import aggregate_candles


BASE = 1_800_000_000


def minute_candle(index, *, open_price=None, high=None, low=None, close=None, volume=1):
    price = 2000.0 + index
    return Candle(
        BASE + index * 60,
        price if open_price is None else open_price,
        price + 2 if high is None else high,
        price - 2 if low is None else low,
        price + 1 if close is None else close,
        volume,
    )


class TimeframeAggregationTests(unittest.TestCase):
    def test_aggregates_complete_five_minute_bars(self):
        candles = [minute_candle(i) for i in range(10)]
        result = aggregate_candles(
            candles, source_timeframe="M1", target_timeframe="M5"
        )
        self.assertEqual(len(result), 2)
        self.assertEqual(result[0].timestamp, BASE)
        self.assertEqual(result[0].open, candles[0].open)
        self.assertEqual(result[0].high, max(c.high for c in candles[:5]))
        self.assertEqual(result[0].low, min(c.low for c in candles[:5]))
        self.assertEqual(result[0].close, candles[4].close)
        self.assertEqual(result[0].volume, 5)

    def test_omits_incomplete_current_bucket(self):
        result = aggregate_candles(
            [minute_candle(i) for i in range(7)],
            source_timeframe="M1", target_timeframe="M5",
        )
        self.assertEqual([c.timestamp for c in result], [BASE])

    def test_omits_bucket_with_missing_source_candle(self):
        candles = [minute_candle(i) for i in range(5) if i != 2]
        result = aggregate_candles(
            candles, source_timeframe="M1", target_timeframe="M5"
        )
        self.assertEqual(result, [])

    def test_rejects_duplicate_or_out_of_order_input(self):
        candles = [minute_candle(0), minute_candle(0)]
        with self.assertRaisesRegex(MarketDataError, "chronological"):
            aggregate_candles(
                candles, source_timeframe="M1", target_timeframe="M5"
            )

    def test_rejects_unaligned_source_candle(self):
        candle = Candle(BASE + 1, 2000, 2001, 1999, 2000, 1)
        with self.assertRaisesRegex(MarketDataError, "aligned"):
            aggregate_candles(
                [candle], source_timeframe="M1", target_timeframe="M5"
            )

    def test_rejects_smaller_or_non_multiple_target(self):
        with self.assertRaisesRegex(MarketDataError, "multiple"):
            aggregate_candles(
                [minute_candle(0)], source_timeframe="M5", target_timeframe="M1"
            )

    def test_rejects_unknown_timeframe(self):
        with self.assertRaisesRegex(MarketDataError, "Unsupported"):
            aggregate_candles(
                [minute_candle(0)], source_timeframe="M2", target_timeframe="M5"
            )

    def test_empty_input_returns_empty_list(self):
        self.assertEqual(
            aggregate_candles([], source_timeframe="M1", target_timeframe="M5"),
            [],
        )


if __name__ == "__main__":
    unittest.main()
