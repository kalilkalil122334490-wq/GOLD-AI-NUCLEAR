import unittest

from engine.analysis import Candle
from engine.advanced_indicators import (
    aroon, chaikin_money_flow, choppiness, dema, fisher_transform,
    heikin_ashi, hma, ichimoku, keltner, mfi, momentum, rate_of_change,
    tema, wma,
)


def sample(n=80):
    out = []
    for i in range(n):
        close = 2300 + i * 0.4 + (i % 5) * 0.1
        out.append(Candle(i + 1, close - 0.1, close + 0.5,
                          close - 0.5, close, 100 + i))
    return out


class AdvancedIndicatorTests(unittest.TestCase):
    def test_moving_average_family(self):
        values = [float(i) for i in range(1, 100)]
        self.assertAlmostEqual(wma(values, 3), (97 + 2 * 98 + 3 * 99) / 6)
        self.assertIsNotNone(dema(values, 10))
        self.assertIsNotNone(tema(values, 10))
        self.assertIsNotNone(hma(values, 16))

    def test_channels_and_ichimoku(self):
        data = sample()
        self.assertIsNotNone(keltner(data))
        cloud = ichimoku(data)
        self.assertIsNotNone(cloud)
        self.assertIn("senkou_a", cloud)
        self.assertIn("senkou_b", cloud)

    def test_volume_flow_indicators(self):
        data = sample()
        self.assertTrue(0 <= mfi(data) <= 100)
        self.assertIsNotNone(chaikin_money_flow(data))

    def test_trend_and_chop_indicators(self):
        data = sample()
        up, down = aroon(data)
        self.assertTrue(0 <= up <= 100)
        self.assertTrue(0 <= down <= 100)
        value = choppiness(data)
        self.assertTrue(0 <= value <= 100)

    def test_momentum_and_fisher(self):
        data = sample()
        closes = [c.close for c in data]
        self.assertGreater(rate_of_change(closes), 0)
        self.assertGreater(momentum(closes), 0)
        self.assertIsNotNone(fisher_transform(data))

    def test_heikin_ashi_is_separate_display_series(self):
        data = sample(5)
        ha = heikin_ashi(data)
        self.assertEqual(len(ha), len(data))
        self.assertNotEqual(ha[-1]["close"], data[-1].close)

    def test_insufficient_history(self):
        data = sample(10)
        self.assertIsNone(ichimoku(data))
        self.assertIsNone(keltner(data, 20, 10))
        self.assertIsNone(mfi(data, 14))


if __name__ == "__main__":
    unittest.main()
