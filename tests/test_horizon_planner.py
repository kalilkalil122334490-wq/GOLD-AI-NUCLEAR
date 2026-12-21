import math
import unittest

from engine.analysis import Candle
from engine.horizon_planner import build_horizon_plan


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


class HorizonPlannerTests(unittest.TestCase):
    def test_builds_two_hour_buy_plan_with_confirmed_trend(self):
        primary = rising_candles()
        confirmation = rising_candles(start=primary[0].timestamp)
        plan = build_horizon_plan(
            primary, horizon_hours=2, now_timestamp=primary[-1].timestamp + 60,
            confirmation_candles=confirmation,
        )
        self.assertEqual(plan.horizon_hours, 2)
        self.assertEqual(plan.direction, "BUY")
        self.assertLess(plan.stop_loss, plan.entry)
        self.assertLess(plan.entry, plan.take_profit_1)
        self.assertLess(plan.take_profit_1, plan.take_profit_2)
        self.assertLess(plan.take_profit_2, plan.take_profit_3)
        self.assertEqual(plan.expires_at, primary[-1].timestamp + 60 + 7200)

    def test_builds_four_hour_plan(self):
        rows = rising_candles()
        plan = build_horizon_plan(
            rows, horizon_hours=4, now_timestamp=rows[-1].timestamp + 60
        )
        self.assertEqual(plan.horizon_hours, 4)
        self.assertIsNotNone(plan.expires_at)

    def test_stale_data_returns_wait_without_entry(self):
        rows = rising_candles()
        plan = build_horizon_plan(
            rows, horizon_hours=2, now_timestamp=rows[-1].timestamp + 10_000
        )
        self.assertEqual(plan.direction, "WAIT")
        self.assertIsNone(plan.entry)
        self.assertIn("stale", plan.warnings[0])

    def test_insufficient_data_returns_wait(self):
        rows = rising_candles(20)
        plan = build_horizon_plan(
            rows, horizon_hours=4, now_timestamp=rows[-1].timestamp + 60
        )
        self.assertEqual(plan.direction, "WAIT")
        self.assertIsNone(plan.stop_loss)

    def test_only_two_or_four_hour_horizons_are_allowed(self):
        with self.assertRaises(ValueError):
            build_horizon_plan(rising_candles(), horizon_hours=3,
                               now_timestamp=rising_candles()[-1].timestamp + 60)


if __name__ == "__main__":
    unittest.main()
