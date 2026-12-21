import unittest

from engine.trade_memory import Outcome, TradeMemory


class TradeMemoryTests(unittest.TestCase):
    def test_one_loss_does_not_block(self):
        memory = TradeMemory([Outcome({"rsi": 0.6}, -1.0, "loss-1")])
        result = memory.assess({"rsi": 0.6})
        self.assertEqual(result.status, "INSUFFICIENT")

    def test_repeated_similar_losses_can_block(self):
        outcomes = [Outcome({"rsi": 0.6}, -1.0, f"loss-{i}") for i in range(8)]
        result = TradeMemory(outcomes).assess({"rsi": 0.6})
        self.assertEqual(result.status, "BLOCK")
        self.assertEqual(result.losses, 8)

    def test_similar_winners_support_but_do_not_guarantee(self):
        outcomes = [Outcome({"rsi": 0.6}, 1.2, f"win-{i}") for i in range(8)]
        result = TradeMemory(outcomes).assess({"rsi": 0.6})
        self.assertEqual(result.status, "SUPPORT")
        self.assertEqual(result.wins, 8)

    def test_json_round_trip(self):
        memory = TradeMemory([Outcome({"rsi": 0.6}, 1.0, "setup-1")])
        restored = TradeMemory.from_json(memory.to_json())
        self.assertEqual(restored.outcomes, memory.outcomes)

    def test_duplicate_setup_id_rejected(self):
        memory = TradeMemory([Outcome({"rsi": 0.6}, 1.0, "same")])
        with self.assertRaises(ValueError):
            memory.add(Outcome({"rsi": 0.5}, -1.0, "same"))

    def test_invalid_feature_rejected(self):
        with self.assertRaises(ValueError):
            Outcome({"rsi": 80.0}, 1.0, "bad").validate()


if __name__ == "__main__":
    unittest.main()
