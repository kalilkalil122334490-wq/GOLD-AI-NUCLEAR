import tempfile
import unittest
from pathlib import Path

from engine.trade_memory import Outcome
from engine.trade_memory_store import SQLiteTradeMemory


class SQLiteTradeMemoryTests(unittest.TestCase):
    def test_outcomes_survive_reopening_database(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "journal" / "trades.sqlite3"
            first = SQLiteTradeMemory(path)
            first.add(Outcome({"rsi": 0.6, "trend": 0.8}, 1.5, "winner-1"))

            reopened = SQLiteTradeMemory(path)
            self.assertEqual(len(reopened.outcomes), 1)
            self.assertEqual(reopened.outcomes[0].setup_id, "winner-1")
            self.assertEqual(reopened.outcomes[0].realized_r, 1.5)
            self.assertEqual(reopened.outcomes[0].features, {"rsi": 0.6, "trend": 0.8})

    def test_duplicate_id_rejected_even_after_reopening(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "trades.sqlite3"
            SQLiteTradeMemory(path).add(Outcome({"rsi": 0.6}, -1.0, "same"))
            reopened = SQLiteTradeMemory(path)
            with self.assertRaises(ValueError):
                reopened.add(Outcome({"rsi": 0.5}, 1.0, "same"))
            self.assertEqual(len(reopened.outcomes), 1)

    def test_assessment_uses_persisted_outcomes(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "trades.sqlite3"
            store = SQLiteTradeMemory(path)
            for index in range(8):
                store.add(Outcome({"rsi": 0.6}, -1.0, f"loss-{index}"))
            result = SQLiteTradeMemory(path).assess({"rsi": 0.6})
            self.assertEqual(result.status, "BLOCK")
            self.assertEqual(result.losses, 8)

    def test_invalid_outcome_is_not_written(self):
        with tempfile.TemporaryDirectory() as directory:
            store = SQLiteTradeMemory(Path(directory) / "trades.sqlite3")
            with self.assertRaises(ValueError):
                store.add(Outcome({"rsi": 2.0}, -1.0, "invalid"))
            self.assertEqual(store.outcomes, ())

    def test_in_memory_database_is_rejected_explicitly(self):
        with self.assertRaises(ValueError):
            SQLiteTradeMemory(":memory:")


if __name__ == "__main__":
    unittest.main()
