import unittest
from engine.probability_gate import evaluate_trade_probability, wilson_lower_bound


class ProbabilityGateTests(unittest.TestCase):
    def test_small_sample_never_passes(self):
        rows = [{"strategy_key": "M15:trend", "status": "completed", "win": True}
                for _ in range(20)]
        result = evaluate_trade_probability(rows, strategy_key="M15:trend")
        self.assertEqual(result["decision"], "WAIT")
        self.assertEqual(result["samples"], 20)

    def test_high_win_rate_but_uncertain_sample_waits(self):
        rows = [{"strategy_key": "M15:trend", "status": "completed", "win": True}
                for _ in range(45)]
        rows += [{"strategy_key": "M15:trend", "status": "completed", "win": False}
                 for _ in range(5)]
        result = evaluate_trade_probability(rows, strategy_key="M15:trend")
        self.assertEqual(result["decision"], "WAIT")
        self.assertLess(result["confidence_lower_bound"], 0.80)

    def test_ineligible_unclosed_and_other_strategies_excluded(self):
        rows = [{"strategy_key": "M15:trend", "status": "open", "win": True}]
        rows += [{"strategy_key": "H1:breakout", "status": "completed", "win": True}
                 for _ in range(100)]
        result = evaluate_trade_probability(rows, strategy_key="M15:trend")
        self.assertEqual(result["samples"], 0)
        self.assertEqual(result["decision"], "WAIT")

    def test_wilson_bound(self):
        self.assertLess(wilson_lower_bound(40, 50), 0.80)
        self.assertGreater(wilson_lower_bound(99, 100), 0.80)

    def test_invalid_data_rejected(self):
        with self.assertRaises(ValueError):
            wilson_lower_bound(4, 0)


if __name__ == "__main__":
    unittest.main()
