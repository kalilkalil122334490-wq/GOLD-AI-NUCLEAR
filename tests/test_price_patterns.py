import unittest

from engine.price_patterns import detect_head_and_shoulders, detect_triangles


class PricePatternTests(unittest.TestCase):
    def test_head_and_shoulders_candidate_waits_for_neckline(self):
        pivots = [
            {"kind": "high", "index": 1, "price": 110, "confirmed_at": 3},
            {"kind": "low", "index": 2, "price": 100, "confirmed_at": 4},
            {"kind": "high", "index": 3, "price": 120, "confirmed_at": 5},
            {"kind": "low", "index": 4, "price": 101, "confirmed_at": 6},
            {"kind": "high", "index": 5, "price": 110.5, "confirmed_at": 7},
        ]
        result = detect_head_and_shoulders(pivots, shoulder_tolerance=2)
        self.assertEqual(result[0]["pattern"], "head_and_shoulders_candidate")
        self.assertEqual(result[0]["status"], "candidate_waiting_for_neckline_break")

    def test_inverse_head_and_shoulders(self):
        pivots = [
            {"kind": "low", "index": 1, "price": 90},
            {"kind": "high", "index": 2, "price": 100},
            {"kind": "low", "index": 3, "price": 80},
            {"kind": "high", "index": 4, "price": 99},
            {"kind": "low", "index": 5, "price": 90.5},
        ]
        result = detect_head_and_shoulders(pivots, shoulder_tolerance=2)
        self.assertEqual(result[0]["pattern"], "inverse_head_and_shoulders_candidate")

    def test_symmetrical_triangle_candidate(self):
        pivots = [
            {"kind": "high", "index": 1, "price": 120},
            {"kind": "low", "index": 2, "price": 100},
            {"kind": "high", "index": 3, "price": 115},
            {"kind": "low", "index": 4, "price": 105},
        ]
        result = detect_triangles(pivots, tolerance=1)
        self.assertEqual(result[0]["pattern"], "symmetrical_triangle_candidate")
        self.assertEqual(result[0]["status"], "candidate_waiting_for_closed_candle_breakout")

    def test_ascending_triangle_candidate(self):
        pivots = [
            {"kind": "high", "index": 1, "price": 120},
            {"kind": "low", "index": 2, "price": 100},
            {"kind": "high", "index": 3, "price": 120.5},
            {"kind": "low", "index": 4, "price": 105},
        ]
        self.assertEqual(detect_triangles(pivots, tolerance=1)[0]["pattern"],
                         "ascending_triangle_candidate")

    def test_invalid_tolerance_rejected(self):
        with self.assertRaises(ValueError):
            detect_triangles([], tolerance=0)


if __name__ == "__main__":
    unittest.main()
