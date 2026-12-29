import unittest
from engine.probability_gate import evaluate_trade_probability


class ProbabilityGateAcceptanceTests(unittest.TestCase):
    def test_accepts_only_when_wilson_lower_bound_clears_80_percent(self):
        outcomes = [
            {"strategy_key": "H1:trend-pullback", "status": "completed", "win": True}
            for _ in range(99)
        ]
        outcomes.append(
            {"strategy_key": "H1:trend-pullback", "status": "completed", "win": False}
        )
        result = evaluate_trade_probability(
            outcomes, strategy_key="H1:trend-pullback", minimum_samples=50, threshold=0.80
        )
        self.assertEqual(result["decision"], "ELIGIBLE")
        self.assertGreaterEqual(result["confidence_lower_bound"], 0.80)
        self.assertTrue(result["not_a_guarantee"])

    def test_raw_rate_above_80_is_not_enough(self):
        outcomes = [
            {"strategy_key": "M5:breakout", "status": "completed", "win": True}
            for _ in range(45)
        ] + [
            {"strategy_key": "M5:breakout", "status": "completed", "win": False}
            for _ in range(5)
        ]
        result = evaluate_trade_probability(outcomes, strategy_key="M5:breakout")
        self.assertGreater(result["estimated_win_rate"], 0.80)
        self.assertEqual(result["decision"], "WAIT")


if __name__ == "__main__":
    unittest.main()
