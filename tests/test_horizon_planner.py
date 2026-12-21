import math
import unittest

from engine.analysis import Candle
from engine.horizon_planner import MarketQuote, build_horizon_plan


def rising_candles(count=100, start=1_800_000_000):
    rows = []
    previous = 2300.0
    for i in range(count):
        close = 2300.0 + i * 0.08 + math.sin(i * 0.8) * 0.7
        high = max(previous, close) + 0.35
        low = min(previous, close) - 0.35
        rows.append(Candle(start + i * 900, previous, high, low, close, 100 + i))
        previous = close
    return rows


def valid_quote(timestamp):
    return MarketQuote("XAUUSD", 2307.80, 2307.82, timestamp, "XM MT5 test fixture")


class HorizonPlannerTests(unittest.TestCase):
    def test_builds_two_hour_buy_plan_with_confirmed_trend(self):
        primary = rising_candles()
        confirmation = rising_candles(start=primary[0].timestamp)
        now = primary[-1].timestamp + 60
        plan = build_horizon_plan(primary, horizon_hours=2, now_timestamp=now,
                                  quote=valid_quote(now), confirmation_candles=confirmation)
        self.assertEqual(plan.direction, "BUY")
        self.assertAlmostEqual(plan.entry, 2307.82, places=5)
        self.assertLess(plan.stop_loss, plan.entry)
        self.assertLess(plan.entry, plan.take_profit_1)
        self.assertLess(plan.take_profit_1, plan.take_profit_2)
        self.assertLess(plan.take_profit_2, plan.take_profit_3)
        self.assertEqual(plan.expires_at, now + 7200)

    def test_builds_four_hour_plan(self):
        rows = rising_candles()
        now = rows[-1].timestamp + 60
        plan = build_horizon_plan(rows, horizon_hours=4, now_timestamp=now,
                                  quote=valid_quote(now))
        self.assertEqual(plan.direction, "BUY")
        self.assertIsNotNone(plan.expires_at)

    def test_missing_quote_returns_wait(self):
        rows = rising_candles()
        plan = build_horizon_plan(rows, horizon_hours=2,
                                  now_timestamp=rows[-1].timestamp + 60)
        self.assertEqual(plan.direction, "WAIT")
        self.assertIn("quote is required", plan.warnings[0])

    def test_stale_quote_returns_wait(self):
        rows = rising_candles()
        now = rows[-1].timestamp + 60
        quote = MarketQuote("XAUUSD", 2307.8, 2307.9, now - 30, "XM")
        plan = build_horizon_plan(rows, horizon_hours=2, now_timestamp=now, quote=quote)
        self.assertEqual(plan.direction, "WAIT")
        self.assertIn("stale", plan.warnings[0])

    def test_invalid_or_wrong_symbol_quote_returns_wait(self):
        rows = rising_candles()
        now = rows[-1].timestamp + 60
        quote = MarketQuote("BTCUSD", 2307.8, 2307.9, now, "XM")
        plan = build_horizon_plan(rows, horizon_hours=2, now_timestamp=now, quote=quote)
        self.assertEqual(plan.direction, "WAIT")
        self.assertIn("symbol", plan.warnings[0])

    def test_wide_spread_returns_wait(self):
        rows = rising_candles()
        now = rows[-1].timestamp + 60
        quote = MarketQuote("XAUUSD", 2300.0, 2302.0, now, "XM")
        plan = build_horizon_plan(rows, horizon_hours=2, now_timestamp=now, quote=quote)
        self.assertEqual(plan.direction, "WAIT")
        self.assertIn("Spread", plan.warnings[0])

    def test_stale_confirmation_returns_wait(self):
        rows = rising_candles()
        old = rising_candles(start=rows[0].timestamp - 20_000)
        now = rows[-1].timestamp + 60
        plan = build_horizon_plan(rows, horizon_hours=2, now_timestamp=now,
                                  quote=valid_quote(now), confirmation_candles=old)
        self.assertEqual(plan.direction, "WAIT")
        self.assertIn("stale", plan.warnings[0])

    def test_stale_data_returns_wait_without_entry(self):
        rows = rising_candles()
        now = rows[-1].timestamp + 10_000
        plan = build_horizon_plan(rows, horizon_hours=2, now_timestamp=now,
                                  quote=valid_quote(now))
        self.assertEqual(plan.direction, "WAIT")
        self.assertIsNone(plan.entry)
        self.assertIn("stale", plan.warnings[0])

    def test_insufficient_data_returns_wait(self):
        rows = rising_candles(20)
        now = rows[-1].timestamp + 60
        plan = build_horizon_plan(rows, horizon_hours=4, now_timestamp=now,
                                  quote=valid_quote(now))
        self.assertEqual(plan.direction, "WAIT")
        self.assertIsNone(plan.stop_loss)

    def test_only_two_or_four_hour_horizons_are_allowed(self):
        rows = rising_candles()
        now = rows[-1].timestamp + 60
        with self.assertRaises(ValueError):
            build_horizon_plan(rows, horizon_hours=3, now_timestamp=now,
                               quote=valid_quote(now))


if __name__ == "__main__":
    unittest.main()
