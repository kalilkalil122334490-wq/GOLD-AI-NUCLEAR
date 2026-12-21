import unittest

from engine.fibonacci import fibonacci_levels


class FibonacciTests(unittest.TestCase):
    def test_uptrend_levels(self):
        result = fibonacci_levels(100, 200, direction="up")
        self.assertAlmostEqual(result["retracements"][61.8], 138.2)
        self.assertAlmostEqual(result["extensions"][161.8], 261.8)

    def test_downtrend_levels(self):
        result = fibonacci_levels(100, 200, direction="down")
        self.assertAlmostEqual(result["retracements"][61.8], 161.8)
        self.assertAlmostEqual(result["extensions"][161.8], 38.2)

    def test_invalid_anchor_rejected(self):
        with self.assertRaises(ValueError):
            fibonacci_levels(200, 100)

    def test_invalid_direction_rejected(self):
        with self.assertRaises(ValueError):
            fibonacci_levels(100, 200, direction="sideways")


if __name__ == "__main__":
    unittest.main()
