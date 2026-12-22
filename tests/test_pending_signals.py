import unittest
from engine.pending_signals import PendingSignal, propose_pending_signals, update_pending_signal
from engine.analysis import Candle


class PendingSignalTests(unittest.TestCase):
    def bars(self, rising=True):
        out, price = [], 2600.0
        for i in range(100):
            op = price
            price += (0.25 if rising else -0.25) + (0.04 if i % 3 else -0.02)
            out.append(Candle(1_800_000_000 + i * 900, op,
                              max(op, price) + 0.18, min(op, price) - 0.18,
                              price, 100 + i % 4))
        return out

    def test_directional_bias_proposes_distinct_pending_orders(self):
        data = self.bars()
        price = data[-1].close
        result = propose_pending_signals(data, bias="BUY", reference_price=price,
                                         now_timestamp=data[-1].timestamp + 1)
        self.assertTrue(all(s.status == "PENDING" for s in result))
        self.assertEqual({s.signal_type for s in result}, {"BUY_STOP", "BUY_LIMIT"})
        self.assertTrue(all(s.stop_loss < s.entry < s.take_profit_3 for s in result))

    def test_stop_entry_is_always_beyond_current_quote(self):
        data = self.bars()
        price = data[-1].close
        result = propose_pending_signals(data, bias="BUY", reference_price=price,
                                         now_timestamp=data[-1].timestamp + 1)
        stop = next(s for s in result if s.signal_type == "BUY_STOP")
        self.assertGreater(stop.entry, price)

    def test_neutral_bias_never_proposes_pending_order(self):
        self.assertEqual(propose_pending_signals(
            self.bars(), bias="WAIT", reference_price=2630,
            now_timestamp=1_800_100_000), ())

    def test_buy_stop_activates_only_after_ask_crosses_entry(self):
        s = PendingSignal("BUY_STOP", "BUY", 100, 95, 105, 110, 115,
                          1000, 2000, "PENDING", "breakout")
        waiting = update_pending_signal(s, bid=99, ask=99.5, now_timestamp=1100)
        active = update_pending_signal(s, bid=100, ask=100.1, now_timestamp=1100)
        self.assertEqual(waiting.status, "PENDING")
        self.assertEqual(active.status, "TRIGGERED")

    def test_expiry_and_invalidation_cancel(self):
        s = PendingSignal("SELL_STOP", "SELL", 95, 105, 90, 85, 80,
                          1000, 1200, "PENDING", "breakdown")
        self.assertEqual(update_pending_signal(s, bid=99, ask=100, now_timestamp=1200).status, "EXPIRED")
        self.assertEqual(update_pending_signal(s, bid=106, ask=106.1, now_timestamp=1100).status, "CANCELLED")

    def test_terminal_state_is_immutable(self):
        s = PendingSignal("BUY_LIMIT", "BUY", 100, 95, 105, 110, 115,
                          1000, 2000, "TRIGGERED", "retest")
        self.assertIs(update_pending_signal(s, bid=99, ask=99.1, now_timestamp=1300), s)


if __name__ == "__main__":
    unittest.main()
