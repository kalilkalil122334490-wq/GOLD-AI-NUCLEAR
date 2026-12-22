import unittest
from engine.analysis import Candle
from engine.multi_timeframe import REQUIRED_FRAMES, analyze_multi_timeframe


class MultiTimeframeTests(unittest.TestCase):
    def make_bars(self, frame, rising=True):
        seconds = {"M1":60,"M5":300,"M15":900,"M30":1800,"H1":3600,"H4":14400,"D1":86400}[frame]
        price = 2600.0
        bars = []
        # align the generated timestamps to each frame boundary
        for i in range(100):
            op = price
            price += (0.35 if rising else -0.35) + (0.02 if i % 4 else -0.01)
            ts = (1_800_000_000 // seconds + i) * seconds
            bars.append(Candle(ts, op, max(op, price)+.1, min(op, price)-.1, price, 100+i%5))
        return bars

    def test_missing_frame_forces_wait(self):
        data = {f:self.make_bars(f) for f in REQUIRED_FRAMES[:-1]}
        result = analyze_multi_timeframe(data)
        self.assertEqual(result.direction, "WAIT")
        self.assertEqual(result.agreement, "INCOMPLETE")

    def test_all_seven_frames_are_reported(self):
        data = {f:self.make_bars(f) for f in REQUIRED_FRAMES}
        result = analyze_multi_timeframe(data)
        self.assertEqual(len(result.frames), 7)
        self.assertEqual(tuple(x.timeframe for x in result.frames), REQUIRED_FRAMES)

    def test_bad_timestamp_alignment_forces_wait(self):
        data = {f:self.make_bars(f) for f in REQUIRED_FRAMES}
        data["M1"][10] = Candle(data["M1"][10].timestamp+1,
            data["M1"][10].open,data["M1"][10].high,data["M1"][10].low,
            data["M1"][10].close,data["M1"][10].volume)
        result = analyze_multi_timeframe(data)
        self.assertEqual(result.direction, "WAIT")
        self.assertEqual(result.agreement, "INVALID")


if __name__ == "__main__":
    unittest.main()
