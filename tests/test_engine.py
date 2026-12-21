import unittest

from engine.analysis import Candle, analyze, atr, ema, rsi, swing_points


def sample_candles(count=80, rising=True):
    rows = []
    price = 2000.0
    for i in range(count):
        step = 0.8 if rising else -0.8
        price += step
        rows.append(Candle(i + 1, price - 0.2, price + 0.4, price - 0.5, price, 100 + i))
    return rows


class IndicatorTests(unittest.TestCase):
    def test_ema_requires_enough_data(self):
        self.assertIsNone(ema([1, 2], 3))
        self.assertAlmostEqual(ema([1, 2, 3], 3), 2.0)

    def test_rsi_flat_series_is_neutral(self):
        self.assertEqual(rsi([10.0] * 20, 14), 50.0)

    def test_atr_is_positive(self):
        self.assertGreater(atr(sample_candles()), 0)

    def test_swing_points_empty_on_monotonic_data(self):
        highs, lows = swing_points(sample_candles())
        self.assertEqual(highs, [])
        self.assertEqual(lows, [])

    def test_invalid_ohlc_rejected(self):
        with self.assertRaises(ValueError):
            Candle(1, 10, 9, 8, 10).validate()


class SignalTests(unittest.TestCase):
    def test_insufficient_data_returns_wait(self):
        self.assertEqual(analyze(sample_candles(20)).direction, "WAIT")

    def test_chronology_required(self):
        data = sample_candles()
        data[-1] = Candle(data[-2].timestamp, data[-1].open, data[-1].high,
                          data[-1].low, data[-1].close, data[-1].volume)
        self.assertEqual(analyze(data).direction, "WAIT")

    def test_strong_rising_series_can_signal_buy(self):
        result = analyze(sample_candles(100, rising=True), min_confidence=0.65)
        self.assertEqual(result.direction, "BUY")
        self.assertIsNotNone(result.stop_loss)
        self.assertLess(result.stop_loss, result.entry)

    def test_strong_falling_series_can_signal_sell(self):
        result = analyze(sample_candles(100, rising=False), min_confidence=0.65)
        self.assertEqual(result.direction, "SELL")
        self.assertIsNotNone(result.stop_loss)
        self.assertGreater(result.stop_loss, result.entry)


if __name__ == "__main__":
    unittest.main()
