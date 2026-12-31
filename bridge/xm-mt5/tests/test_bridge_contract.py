#!/usr/bin/env python3
"""Static safety/contract checks for the read-only XM MT5 bridge prototype."""
from pathlib import Path
import json
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
EA = (ROOT / "GoldXmReadOnlyBridge.mq5").read_text(encoding="utf-8")
SCHEMA = json.loads((ROOT / "xm-mt5-bridge.schema.json").read_text(encoding="utf-8"))


class ReadOnlyBridgeContractTests(unittest.TestCase):
    def test_no_trade_execution_api_or_trade_library(self):
        forbidden = (
            r"\bCTrade\b", r"\bOrderSend\s*\(", r"\bOrderModify\s*\(",
            r"\bOrderClose\s*\(", r"\bPositionOpen\s*\(",
            r"\bPositionClose\s*\(", r"\bOrderDelete\s*\(",
        )
        for pattern in forbidden:
            self.assertIsNone(re.search(pattern, EA), f"forbidden API found: {pattern}")

    def test_only_expected_market_read_apis_are_used(self):
        self.assertIn("SymbolInfoTick(", EA)
        self.assertIn("CopyRates(", EA)
        self.assertNotIn("AccountInfo", EA)

    def test_all_seven_timeframes_are_declared(self):
        for tf in ("PERIOD_M1", "PERIOD_M5", "PERIOD_M15", "PERIOD_M30",
                   "PERIOD_H1", "PERIOD_H4", "PERIOD_D1"):
            self.assertIn(tf, EA)

    def test_history_batch_and_incremental_completed_bars(self):
        self.assertIn("InpHistoryBars  = 400", EA)
        self.assertIn("InpHistoryBars < 220", EA)
        self.assertIn("InpHistoryBars > 1000", EA)
        self.assertRegex(EA, r"CopyRates\([^;]+,\s*1,\s*InpHistoryBars,\s*bars\)")
        self.assertIn('candle_batch', EA)
        self.assertIn('completed', EA)
        self.assertIn('true', EA)
        self.assertIn("g_history_sent[index] = true", EA)

    def test_failed_or_short_history_is_not_marked_ready(self):
        self.assertIn("if(copied != InpHistoryBars)", EA)
        self.assertIn("g_history_sent[index] = true", EA)
        self.assertIn("g_history_retry_after[i] = TimeLocal() + 30", EA)

    def test_wire_schema_is_valid_and_covers_all_message_types(self):
        self.assertEqual(SCHEMA["$schema"], "https://json-schema.org/draft/2020-12/schema")
        variants = {item["properties"]["type"]["const"]: item for item in SCHEMA["oneOf"]}
        self.assertEqual(set(variants), {"quote", "candle_batch", "candle"})
        self.assertEqual(variants["quote"]["properties"]["source"]["const"], "XM_MT5")
        self.assertEqual(variants["candle_batch"]["properties"]["bars"]["minItems"], 220)
        self.assertEqual(variants["candle_batch"]["properties"]["bars"]["maxItems"], 1000)
        self.assertEqual(variants["candle_batch"]["properties"]["timeframe"]["enum"],
                         ["M1", "M5", "M15", "M30", "H1", "H4", "D1"])
        self.assertTrue(variants["candle"]["properties"]["completed"]["const"])

    def test_transport_requires_https_and_separate_bearer_token(self):
        self.assertIn('StringFind(url, "https://") == 0', EA)
        self.assertIn("Authorization: Bearer ", EA)
        self.assertNotIn("inpaccountpassword", EA.lower())


if __name__ == "__main__":
    unittest.main(verbosity=2)
