#!/usr/bin/env python3
"""Behavioral tests for the loopback-only XM bridge receiver."""
import sys
import tempfile
import unittest
import json
import os
import threading
import time
from http.server import ThreadingHTTPServer
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from unittest.mock import patch
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "relay"))
from receiver import Handler, Store, ValidationError, parse_candle_query, validate_message


NOW = 1_800_000_000


def bar(ts):
    return {"time": ts, "open": 2300.0, "high": 2310.0, "low": 2290.0,
            "close": 2305.0, "tick_volume": 12, "completed": True}


def envelope(kind, **extra):
    return {"schema": "gold-xm-bridge.v1", "type": kind, "symbol": "XAUUSD",
            "source": "XM_MT5", **extra}


class ReceiverValidationTests(unittest.TestCase):
    def test_accepts_valid_quote(self):
        msg = envelope("quote", bid=2300.0, ask=2300.5, time_msc=NOW * 1000)
        self.assertEqual(validate_message(msg, "XAUUSD", NOW)["type"], "quote")

    def test_rejects_crossed_quote_and_wrong_symbol(self):
        with self.assertRaisesRegex(ValidationError, "crossed_quote"):
            validate_message(envelope("quote", bid=2301.0, ask=2300.0,
                                      time_msc=NOW * 1000), "XAUUSD", NOW)
        with self.assertRaisesRegex(ValidationError, "symbol_not_allowed"):
            validate_message(envelope("quote", bid=1.0, ask=2.0,
                                      time_msc=NOW * 1000), "EURUSD", NOW)

    def test_rejects_nan_and_future_quote(self):
        with self.assertRaisesRegex(ValidationError, "quote_stale"):
            validate_message(envelope("quote", bid=1.0, ask=2.0,
                                      time_msc=(NOW - 31) * 1000), "XAUUSD", NOW)
        with self.assertRaises(ValidationError):
            validate_message(envelope("quote", bid=float("nan"), ask=2.0,
                                      time_msc=NOW * 1000), "XAUUSD", NOW)
        with self.assertRaisesRegex(ValidationError, "quote_time_in_future"):
            validate_message(envelope("quote", bid=1.0, ask=2.0,
                                      time_msc=(NOW + 61) * 1000), "XAUUSD", NOW)

    def test_batch_requires_220_to_1000_sorted_completed_bars(self):
        msg = envelope("candle_batch", timeframe="M1", bars=[bar(NOW - 300 + i) for i in range(220)])
        checked = validate_message(msg, "XAUUSD", NOW)
        self.assertEqual(len(checked["bars"]), 220)
        bad = envelope("candle_batch", timeframe="M1", bars=[bar(NOW - 1), bar(NOW - 2)] + [bar(NOW - 220 + i) for i in range(218)])
        with self.assertRaisesRegex(ValidationError, "batch_times_not_strictly_increasing"):
            validate_message(bad, "XAUUSD", NOW)

    def test_rejects_incomplete_or_impossible_bar(self):
        b = bar(NOW - 1)
        b["completed"] = False
        with self.assertRaisesRegex(ValidationError, "bar_not_completed"):
            validate_message(envelope("candle", timeframe="M5", **b), "XAUUSD", NOW)
        b = bar(NOW - 1)
        b["high"] = 2200.0
        with self.assertRaisesRegex(ValidationError, "bar_high_invalid"):
            validate_message(envelope("candle", timeframe="M5", **b), "XAUUSD", NOW)


    def test_read_api_store_returns_latest_quote_and_ascending_candles(self):
        with tempfile.TemporaryDirectory() as tmp:
            store = Store(str(Path(tmp) / "relay.sqlite3"))
            quote = validate_message(envelope("quote", bid=2300.0, ask=2300.5,
                                               time_msc=NOW * 1000), "XAUUSD", NOW)
            store.save(quote, NOW)
            self.assertEqual(store.latest_quote("XAUUSD")["bid"], 2300.0)
            batch = envelope("candle_batch", timeframe="M1",
                             bars=[bar(NOW - 220 + i) for i in range(220)])
            store.save(validate_message(batch, "XAUUSD", NOW), NOW)
            candles = store.candles("XAUUSD", "M1", 10)
            self.assertEqual(len(candles), 10)
            self.assertEqual([c["time"] for c in candles],
                             sorted(c["time"] for c in candles))
            self.assertTrue(all(c["completed"] for c in candles))

    def test_store_rejects_old_quote_and_out_of_order_candle(self):
        with tempfile.TemporaryDirectory() as tmp:
            store = Store(str(Path(tmp) / "relay.sqlite3"))
            q = validate_message(envelope("quote", bid=2300.0, ask=2301.0,
                                          time_msc=NOW * 1000), "XAUUSD", NOW)
            store.save(q, NOW)
            old_q = dict(q, time_msc=NOW * 1000 - 1)
            with self.assertRaisesRegex(ValidationError, "quote_not_newer_than_latest"):
                store.save(old_q, NOW)
            batch = envelope("candle_batch", timeframe="M1",
                             bars=[bar(NOW - 220 + i) for i in range(220)])
            store.save(validate_message(batch, "XAUUSD", NOW), NOW)
            old_candle = validate_message(envelope("candle", timeframe="M1", **bar(NOW)),
                                           "XAUUSD", NOW)
            store.save(old_candle, NOW)
            with self.assertRaisesRegex(ValidationError, "candle_not_newer_than_latest"):
                store.save(old_candle, NOW)


    def test_candle_query_parser_accepts_valid_defaults_and_limits(self):
        self.assertEqual(parse_candle_query("timeframe=M1"), ("M1", 400))
        self.assertEqual(parse_candle_query("timeframe=H4&limit=220"), ("H4", 220))
        self.assertEqual(parse_candle_query("timeframe=D1&limit=1000"), ("D1", 1000))

    def test_candle_query_parser_rejects_malformed_or_ambiguous_queries(self):
        invalid = [
            "timeframe",                 # missing '=' with strict parsing
            "timeframe=M1&limit",        # malformed second parameter
            "timeframe=M1&timeframe=H1", # duplicate timeframe
            "timeframe=M1&limit=10&x=1",
            "timeframe=UNKNOWN",
            "timeframe=M1&limit=not-a-number",
            "timeframe=M1&limit=0",
            "timeframe=M1&limit=1001",
        ]
        for query in invalid:
            with self.subTest(query=query):
                with self.assertRaises(ValidationError):
                    parse_candle_query(query)


class ReceiverHttpReadApiTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.store = Store(str(Path(self.tmp.name) / "http-relay.sqlite3"))
        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.server.store = self.store
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()
        self.base = "http://127.0.0.1:%d" % self.server.server_address[1]
        self.env = patch.dict(os.environ, {
            "XM_RELAY_READ_TOKEN": "test-read-token",
            "XM_RELAY_TOKEN": "test-publish-token",
            "XM_SYMBOL": "XAUUSD",
        })
        self.env.start()

    def tearDown(self):
        self.env.stop()
        self.server.shutdown()
        self.server.server_close()
        self.thread.join(timeout=2)
        self.store.db.close()
        self.tmp.cleanup()

    def get(self, path, token="test-read-token", proto="https"):
        headers = {}
        if proto is not None:
            headers["X-Forwarded-Proto"] = proto
        if token is not None:
            headers["Authorization"] = "Bearer " + token
        request = Request(self.base + path, headers=headers)
        try:
            with urlopen(request, timeout=3) as response:
                return response.status, json.loads(response.read())
        except HTTPError as exc:
            return exc.code, json.loads(exc.read())

    def test_http_read_api_rejects_malformed_query_with_400(self):
        status, body = self.get("/v1/candles?timeframe")
        self.assertEqual(status, 400)
        self.assertEqual(body["error"], "query_parameters_invalid")

    def test_http_read_api_requires_separate_read_token(self):
        status, body = self.get("/v1/candles?timeframe=M1", token="wrong")
        self.assertEqual(status, 401)
        self.assertEqual(body["error"], "unauthorized")


    def test_http_read_api_fails_closed_when_read_token_is_not_configured(self):
        with patch.dict(os.environ, {"XM_RELAY_READ_TOKEN": ""}):
            status, body = self.get("/v1/candles?timeframe=M1")
        self.assertEqual(status, 503)
        self.assertEqual(body["error"], "read_token_not_configured")

    def test_http_read_api_requires_forwarded_https(self):
        status, body = self.get("/v1/candles?timeframe=M1", proto=None)
        self.assertEqual(status, 400)
        self.assertEqual(body["error"], "https_required")

    def test_http_quote_api_returns_404_when_no_quote_is_available(self):
        status, body = self.get("/v1/quote")
        self.assertEqual(status, 404)
        self.assertEqual(body["error"], "quote_unavailable")

    def test_http_quote_api_rejects_stale_broker_quote(self):
        stale_ms = (int(time.time()) - 31) * 1000
        self.store.save({
            "type": "quote", "symbol": "XAUUSD", "bid": 2300.0,
            "ask": 2300.5, "time_msc": stale_ms, "source": "XM_MT5",
        })
        status, body = self.get("/v1/quote")
        self.assertEqual(status, 503)
        self.assertEqual(body["error"], "quote_stale")


    def post(self, path, payload, token="test-publish-token", proto="https"):
        headers = {"Content-Type": "application/json"}
        if proto is not None:
            headers["X-Forwarded-Proto"] = proto
        if token is not None:
            headers["Authorization"] = "Bearer " + token
        request = Request(self.base + path, data=json.dumps(payload).encode(),
                          headers=headers, method="POST")
        try:
            with urlopen(request, timeout=3) as response:
                return response.status, json.loads(response.read())
        except HTTPError as exc:
            return exc.code, json.loads(exc.read())

    def test_http_publisher_accepts_write_token_and_persists_quote(self):
        payload = envelope("quote", bid=2300.0, ask=2300.5,
                           time_msc=int(time.time() * 1000))
        status, body = self.post("/v1/quote", payload)
        self.assertEqual(status, 202)
        self.assertTrue(body["accepted"])
        self.assertEqual(self.store.latest_quote("XAUUSD")["source"], "XM_MT5")

    def test_read_token_cannot_publish_quotes(self):
        payload = envelope("quote", bid=2300.0, ask=2300.5,
                           time_msc=int(time.time() * 1000))
        status, body = self.post("/v1/quote", payload, token="test-read-token")
        self.assertEqual(status, 401)
        self.assertEqual(body["error"], "unauthorized")

    def test_publish_token_cannot_read_quote_api(self):
        status, body = self.get("/v1/quote", token="test-publish-token")
        self.assertEqual(status, 401)
        self.assertEqual(body["error"], "unauthorized")

    def test_http_read_api_returns_chronological_candles(self):
        now = int(time.time())
        batch = envelope("candle_batch", timeframe="M1",
                         bars=[bar(now - 220 + i) for i in range(220)])
        self.store.save(validate_message(batch, "XAUUSD", now), now)
        status, body = self.get("/v1/candles?timeframe=M1&limit=5")
        self.assertEqual(status, 200)
        self.assertEqual(body["source"], "XM_MT5")
        self.assertEqual(len(body["candles"]), 5)
        stamps = [item["time"] for item in body["candles"]]
        self.assertEqual(stamps, sorted(stamps))
        self.assertTrue(all(item["completed"] for item in body["candles"]))


if __name__ == "__main__":
    unittest.main(verbosity=2)
