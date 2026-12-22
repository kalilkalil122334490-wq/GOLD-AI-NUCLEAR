import json
import unittest
from unittest.mock import patch

from engine.biquote import BiquoteClient, BiquoteError, INTERVALS
from engine.market_data import TIMEFRAME_SECONDS


class FakeResponse:
    def __init__(self, payload):
        self.payload = json.dumps(payload).encode()

    def __enter__(self):
        return self

    def __exit__(self, *args):
        return False

    def read(self):
        return self.payload


class BiquoteClientTests(unittest.TestCase):
    def test_all_seven_timeframes_are_mapped(self):
        self.assertEqual(set(INTERVALS), {"M1", "M5", "M15", "M30", "H1", "H4", "D1"})
        self.assertIn("D1", TIMEFRAME_SECONDS)

    @patch("engine.biquote.urlopen")
    def test_parses_quote_and_preserves_upstream_source(self, mocked):
        mocked.return_value = FakeResponse({
            "symbol": "XAUUSD", "bid": 4300.1, "ask": 4300.3,
            "timestamp": "2026-12-22T08:00:00Z", "source": "Example MT5 Feed"
        })
        quote = BiquoteClient().quote()
        self.assertEqual(quote.symbol, "XAUUSD")
        self.assertAlmostEqual(quote.bid, 4300.1)
        self.assertEqual(quote.source, "Example MT5 Feed")
        self.assertEqual(quote.timestamp, 1797926400)

    @patch("engine.biquote.urlopen")
    def test_parses_candles_and_sorts_chronologically(self, mocked):
        mocked.return_value = FakeResponse({
            "symbol": "XAUUSD", "interval": "1m",
            "bars": [
                {"openTime": "2026-12-22T08:01:00Z", "open": 2, "high": 4, "low": 1, "close": 3, "tickVolume": 12},
                {"openTime": "2026-12-22T08:00:00Z", "open": 1, "high": 3, "low": 0.5, "close": 2, "tickVolume": 10},
            ]
        })
        candles = BiquoteClient().candles("M1", 2)
        self.assertEqual(len(candles), 2)
        self.assertLess(candles[0].timestamp, candles[1].timestamp)
        self.assertEqual(candles[0].volume, 10)

    @patch("engine.biquote.urlopen")
    def test_rejects_empty_candle_response(self, mocked):
        mocked.return_value = FakeResponse({"symbol": "XAUUSD", "bars": []})
        with self.assertRaisesRegex(BiquoteError, "No M5 OHLC bars"):
            BiquoteClient().candles("M5", 10)

    @patch("engine.biquote.urlopen")
    def test_rejects_invalid_ohlc_range(self, mocked):
        mocked.return_value = FakeResponse({
            "bars": [
                {"openTime": "2026-12-22T08:00:00Z", "open": 2, "high": 1,
                 "low": 0.5, "close": 2, "tickVolume": 10}
            ]
        })
        with self.assertRaisesRegex(BiquoteError, "Invalid M1 OHLC candle"):
            BiquoteClient().candles("M1", 1)

    @patch("engine.biquote.urlopen")
    def test_rejects_duplicate_candle_timestamps(self, mocked):
        bar = {"openTime": "2026-12-22T08:00:00Z", "open": 2, "high": 3,
               "low": 1, "close": 2.5, "tickVolume": 10}
        mocked.return_value = FakeResponse({"bars": [bar, bar]})
        with self.assertRaisesRegex(BiquoteError, "duplicate timestamps"):
            BiquoteClient().candles("M1", 2)

    @patch("engine.biquote.urlopen")
    def test_rejects_misaligned_timeframe_timestamp(self, mocked):
        mocked.return_value = FakeResponse({
            "bars": [
                {"openTime": "2026-12-22T08:01:30Z", "open": 2, "high": 3,
                 "low": 1, "close": 2.5, "tickVolume": 10}
            ]
        })
        with self.assertRaisesRegex(BiquoteError, "not aligned"):
            BiquoteClient().candles("M1", 1)

    def test_rejects_unknown_timeframe(self):
        with self.assertRaises(ValueError):
            BiquoteClient().candles("W1")


if __name__ == "__main__":
    unittest.main()
