import unittest

from engine.price_structure import (
    confirmed_pivots,
    detect_double_patterns,
    detect_fair_value_gaps,
    detect_liquidity_sweeps,
    support_resistance_zones,
)


def candle(high, low, close=None):
    return {"high": high, "low": low, "close": (high + low) / 2 if close is None else close}


class PriceStructureTests(unittest.TestCase):
    def test_pivots_are_only_emitted_after_right_confirmation_bars(self):
        bars = [candle(10, 8), candle(11, 7), candle(15, 6),
                candle(12, 7), candle(11, 8), candle(10, 9)]
        pivots = confirmed_pivots(bars, left=2, right=2)
        peak = next(p for p in pivots if p["kind"] == "high")
        self.assertEqual(peak["index"], 2)
        self.assertEqual(peak["confirmed_at"], 4)

    def test_support_resistance_clusters_nearby_confirmed_pivots(self):
        pivots = [
            {"kind": "high", "price": 200.0},
            {"kind": "low", "price": 200.4},
            {"kind": "high", "price": 210.0},
        ]
        zones = support_resistance_zones(pivots, tolerance=1.0)
        self.assertEqual(zones[0]["touches"], 2)
        self.assertAlmostEqual(zones[0]["center"], 200.2)

    def test_double_top_is_candidate_not_confirmed_breakout(self):
        pivots = [
            {"kind": "high", "index": 3, "price": 210, "confirmed_at": 5},
            {"kind": "high", "index": 8, "price": 210.5, "confirmed_at": 10},
        ]
        found = detect_double_patterns(pivots, tolerance=1.0)
        self.assertEqual(found[0]["pattern"], "double_top_candidate")
        self.assertEqual(found[0]["status"], "candidate_waiting_for_neckline_break")

    def test_bullish_and_bearish_fvg(self):
        bullish = [candle(10, 8), candle(14, 9), candle(13, 11)]
        bearish = [candle(14, 12), candle(13, 10), candle(11, 8)]
        self.assertEqual(detect_fair_value_gaps(bullish)[0]["kind"], "bullish_fvg")
        self.assertEqual(detect_fair_value_gaps(bearish)[0]["kind"], "bearish_fvg")

    def test_liquidity_sweep_requires_wick_through_and_close_back(self):
        bars = [candle(10, 8, 9) for _ in range(3)]
        bars.append(candle(12, 8.5, 9.5))
        events = detect_liquidity_sweeps(bars, lookback=3)
        self.assertEqual(events[0]["kind"], "buy_side_sweep_candidate")
        self.assertEqual(events[0]["level"], 10)

    def test_invalid_ohlc_rejected(self):
        with self.assertRaises(ValueError):
            confirmed_pivots([candle(10, 8), candle(7, 9), candle(10, 8)])


if __name__ == "__main__":
    unittest.main()
