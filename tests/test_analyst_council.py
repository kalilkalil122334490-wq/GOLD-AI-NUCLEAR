import unittest
from engine.analysis import Candle
from engine.analyst_council import analyze_council


class AnalystCouncilTests(unittest.TestCase):
    def candles(self, count=100, rising=True):
        out = []
        price = 2600.0
        for i in range(count):
            delta = (0.35 if rising else -0.35) + (0.08 if i % 3 else -0.04)
            op = price
            price += delta
            out.append(Candle(1_800_000_000 + i * 60, op, max(op, price) + .12,
                              min(op, price) - .12, price, 100 + i % 7))
        return out

    def test_returns_twenty_specialist_votes(self):
        result = analyze_council(self.candles())
        self.assertEqual(len(result.votes), 20)
        self.assertEqual({v.analyst_id for v in result.votes}, set(range(1, 21)))

    def test_insufficient_data_abstains(self):
        result = analyze_council(self.candles(20))
        self.assertEqual(result.direction, "WAIT")
        self.assertEqual(result.neutral_count, 20)

    def test_invalid_chronology_abstains(self):
        data = self.candles()
        data[5] = Candle(data[4].timestamp, data[5].open, data[5].high,
                         data[5].low, data[5].close, data[5].volume)
        result = analyze_council(data)
        self.assertEqual(result.direction, "WAIT")

    def test_unsupported_timeframe_rejected(self):
        with self.assertRaises(ValueError):
            analyze_council(self.candles(), timeframe="W1")


if __name__ == "__main__":
    unittest.main()
