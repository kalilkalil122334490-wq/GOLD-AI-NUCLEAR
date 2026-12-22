import unittest

from engine.analysis import Candle
from engine.indicators import (
    adx, bollinger, cci, classic_pivots, donchian, macd, obv,
    sma, stochastic, vwap, williams_r,
)


def candles(n=60):
    out = []
    price = 2300.0
    for i in range(n):
        price += 0.25
        out.append(Candle(i + 1, price - 0.1, price + 0.5, price - 0.4, price, 10 + i))
    return out


class IndicatorSuiteTests(unittest.TestCase):
    def test_sma_and_bollinger(self):
        self.assertEqual(sma([1, 2, 3, 4], 2), 3.5)
        bands = bollinger([1, 2, 3, 4], 4)
        self.assertAlmostEqual(bands[0], 2.5)
        self.assertGreater(bands[1], bands[0])
        self.assertLess(bands[2], bands[0])

    def test_macd_returns_line_signal_histogram(self):
        result = macd([float(i) for i in range(60)])
        self.assertIsNotNone(result)
        self.assertAlmostEqual(result[2], result[0] - result[1])

    def test_macd_tracks_all_bars_before_slow_seed(self):
        rising = [float(i) for i in range(60)]
        changed = rising.copy()
        changed[15] += 100
        self.assertNotEqual(macd(rising)[0], macd(changed)[0])

    def test_oscillators_are_bounded(self):
        data = candles()
        stoch = stochastic(data)
        self.assertTrue(0 <= stoch[0] <= 100)
        self.assertTrue(-100 <= williams_r(data) <= 0)
        self.assertIsNotNone(cci(data))

    def test_volume_indicators(self):
        data = candles()
        self.assertIsNotNone(obv(data))
        self.assertGreater(vwap(data), 0)

    def test_channel_and_adx(self):
        data = candles()
        self.assertIsNotNone(donchian(data))
        result = adx(data)
        self.assertIsNotNone(result)
        self.assertTrue(0 <= result[0] <= 100)
        self.assertGreater(result[1], result[2])

    def test_adx_includes_latest_bar_direction(self):
        data = candles()
        baseline = adx(data)
        last = data[-1]
        data[-1] = Candle(last.timestamp, last.open, last.high + 5, last.low, last.close, last.volume)
        updated = adx(data)
        self.assertNotEqual(baseline[1], updated[1])

    def test_classic_pivots(self):
        levels = classic_pivots(2350, 2300, 2325)
        self.assertAlmostEqual(levels["pivot"], (2350 + 2300 + 2325) / 3)
        self.assertGreater(levels["r1"], levels["pivot"])
        self.assertLess(levels["s1"], levels["pivot"])

    def test_insufficient_history_returns_none(self):
        self.assertIsNone(macd([1.0, 2.0, 3.0]))
        self.assertIsNone(stochastic(candles(10)))
        self.assertIsNone(adx(candles(10)))


if __name__ == "__main__":
    unittest.main()
