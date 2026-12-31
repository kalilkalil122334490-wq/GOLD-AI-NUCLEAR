#!/usr/bin/env python3
"""Local-only, read-only receiver for GOLD AI NUCLEAR XM MT5 bridge messages.

Run behind a trusted TLS reverse proxy. This process binds to loopback only.
"""
from __future__ import annotations

import hmac
import json
import math
import os
import re
import sqlite3
import time
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse
from typing import Any

SCHEMA = "gold-xm-bridge.v1"
TIMEFRAMES = {"M1", "M5", "M15", "M30", "H1", "H4", "D1"}
MAX_BODY = 2_000_000
MAX_FUTURE_SECONDS = 60
MAX_QUOTE_AGE_SECONDS = 30


class ValidationError(ValueError):
    pass


def _positive_number(value: Any, field: str) -> float:
    if isinstance(value, bool) or not isinstance(value, (int, float)) or not math.isfinite(value) or value <= 0:
        raise ValidationError(f"{field}_must_be_positive_number")
    return float(value)


def _validate_bar(bar: Any, now_s: int) -> dict:
    if not isinstance(bar, dict):
        raise ValidationError("bar_must_be_object")
    required = {"time", "open", "high", "low", "close", "tick_volume", "completed"}
    if set(bar) != required:
        raise ValidationError("bar_fields_invalid")
    ts = bar["time"]
    if isinstance(ts, bool) or not isinstance(ts, int) or ts < 1 or ts > now_s + MAX_FUTURE_SECONDS:
        raise ValidationError("bar_time_invalid")
    prices = {k: _positive_number(bar[k], k) for k in ("open", "high", "low", "close")}
    if prices["high"] < max(prices["open"], prices["close"], prices["low"]):
        raise ValidationError("bar_high_invalid")
    if prices["low"] > min(prices["open"], prices["close"], prices["high"]):
        raise ValidationError("bar_low_invalid")
    volume = bar["tick_volume"]
    if isinstance(volume, bool) or not isinstance(volume, int) or volume < 0:
        raise ValidationError("tick_volume_invalid")
    if bar["completed"] is not True:
        raise ValidationError("bar_not_completed")
    return {"time": ts, **prices, "tick_volume": volume, "completed": True}


def validate_message(message: Any, expected_symbol: str, now_s: int | None = None) -> dict:
    now_s = int(time.time()) if now_s is None else int(now_s)
    if not isinstance(message, dict):
        raise ValidationError("message_must_be_object")
    kind = message.get("type")
    if message.get("schema") != SCHEMA or message.get("source") != "XM_MT5":
        raise ValidationError("schema_or_source_invalid")
    if message.get("symbol") != expected_symbol:
        raise ValidationError("symbol_not_allowed")

    if kind == "quote":
        if set(message) != {"schema", "type", "symbol", "bid", "ask", "time_msc", "source"}:
            raise ValidationError("quote_fields_invalid")
        bid = _positive_number(message["bid"], "bid")
        ask = _positive_number(message["ask"], "ask")
        stamp = message["time_msc"]
        if ask < bid:
            raise ValidationError("crossed_quote")
        if isinstance(stamp, bool) or not isinstance(stamp, int) or stamp < 1:
            raise ValidationError("quote_time_invalid")
        if stamp > (now_s + MAX_FUTURE_SECONDS) * 1000:
            raise ValidationError("quote_time_in_future")
        if stamp < (now_s - MAX_QUOTE_AGE_SECONDS) * 1000:
            raise ValidationError("quote_stale")
        return {"type": kind, "symbol": expected_symbol, "bid": bid, "ask": ask,
                "time_msc": stamp, "source": "XM_MT5"}

    if kind == "candle_batch":
        if set(message) != {"schema", "type", "symbol", "timeframe", "source", "bars"}:
            raise ValidationError("batch_fields_invalid")
        tf, bars = message["timeframe"], message["bars"]
        if not isinstance(tf, str) or tf not in TIMEFRAMES:
            raise ValidationError("timeframe_invalid")
        if not isinstance(bars, list) or not 220 <= len(bars) <= 1000:
            raise ValidationError("batch_size_invalid")
        checked = [_validate_bar(b, now_s) for b in bars]
        times = [b["time"] for b in checked]
        if times != sorted(set(times)):
            raise ValidationError("batch_times_not_strictly_increasing")
        return {"type": kind, "symbol": expected_symbol, "timeframe": tf,
                "source": "XM_MT5", "bars": checked}

    if kind == "candle":
        if set(message) != {"schema", "type", "symbol", "timeframe", "time", "open",
                            "high", "low", "close", "tick_volume", "completed", "source"}:
            raise ValidationError("candle_fields_invalid")
        tf = message["timeframe"]
        if tf not in TIMEFRAMES:
            raise ValidationError("timeframe_invalid")
        bar = _validate_bar({k: message[k] for k in
                             ("time", "open", "high", "low", "close", "tick_volume", "completed")}, now_s)
        return {"type": kind, "symbol": expected_symbol, "timeframe": tf,
                "source": "XM_MT5", **bar}
    raise ValidationError("message_type_invalid")


class Store:
    def __init__(self, path: str):
        self.db = sqlite3.connect(path, check_same_thread=False)
        self.lock = threading.RLock()
        self.db.execute("PRAGMA journal_mode=WAL")
        self.db.execute("""CREATE TABLE IF NOT EXISTS quotes (
            symbol TEXT PRIMARY KEY, bid REAL NOT NULL, ask REAL NOT NULL,
            time_msc INTEGER NOT NULL, received_at INTEGER NOT NULL, source TEXT NOT NULL)""")
        self.db.execute("""CREATE TABLE IF NOT EXISTS candles (
            symbol TEXT NOT NULL, timeframe TEXT NOT NULL, time INTEGER NOT NULL,
            open REAL NOT NULL, high REAL NOT NULL, low REAL NOT NULL, close REAL NOT NULL,
            tick_volume INTEGER NOT NULL, source TEXT NOT NULL,
            PRIMARY KEY(symbol,timeframe,time))""")
        self.db.commit()


    def latest_quote(self, symbol: str) -> dict | None:
        with self.lock:
            row = self.db.execute(
                "SELECT bid,ask,time_msc,received_at,source FROM quotes WHERE symbol=?",
                (symbol,)).fetchone()
        if row is None:
            return None
        return {"symbol": symbol, "bid": row[0], "ask": row[1], "time_msc": row[2],
                "received_at": row[3], "source": row[4]}

    def candles(self, symbol: str, timeframe: str, limit: int) -> list[dict]:
        with self.lock:
            rows = self.db.execute(
                """SELECT time,open,high,low,close,tick_volume,source FROM candles
                   WHERE symbol=? AND timeframe=? ORDER BY time DESC LIMIT ?""",
                (symbol, timeframe, limit)).fetchall()
        rows.reverse()
        return [{"time": r[0], "open": r[1], "high": r[2], "low": r[3],
                 "close": r[4], "tick_volume": r[5], "source": r[6],
                 "completed": True} for r in rows]

    def save(self, message: dict, received_at: int | None = None) -> None:
        received_at = int(time.time()) if received_at is None else int(received_at)
        with self.lock, self.db:
            if message["type"] == "quote":
                row = self.db.execute("SELECT time_msc FROM quotes WHERE symbol=?",
                                      (message["symbol"],)).fetchone()
                if row and message["time_msc"] <= row[0]:
                    raise ValidationError("quote_not_newer_than_latest")
                self.db.execute("""INSERT INTO quotes VALUES(?,?,?,?,?,?)
                    ON CONFLICT(symbol) DO UPDATE SET bid=excluded.bid, ask=excluded.ask,
                    time_msc=excluded.time_msc, received_at=excluded.received_at,
                    source=excluded.source""",
                    (message["symbol"], message["bid"], message["ask"],
                     message["time_msc"], received_at, message["source"]))
                return
            bars = message["bars"] if message["type"] == "candle_batch" else [message]
            tf = message["timeframe"]
            if message["type"] == "candle_batch":
                self.db.execute("DELETE FROM candles WHERE symbol=? AND timeframe=?",
                                (message["symbol"], tf))
            else:
                row = self.db.execute(
                    "SELECT MAX(time) FROM candles WHERE symbol=? AND timeframe=?",
                    (message["symbol"], tf)).fetchone()
                if row and row[0] is not None and bars[0]["time"] <= row[0]:
                    raise ValidationError("candle_not_newer_than_latest")
            for b in bars:
                self.db.execute("""INSERT INTO candles
                    VALUES(?,?,?,?,?,?,?,?,?)""",
                    (message["symbol"], tf, b["time"], b["open"], b["high"], b["low"],
                     b["close"], b["tick_volume"], message["source"]))


def parse_candle_query(query: str) -> tuple[str, int]:
    """Validate the read-only candle query without leaking parser exceptions as HTTP 500s."""
    try:
        params = parse_qs(query, strict_parsing=True)
    except ValueError as exc:
        raise ValidationError("query_parameters_invalid") from exc
    if set(params) not in ({"timeframe"}, {"timeframe", "limit"}):
        raise ValidationError("query_parameters_invalid")
    tf_values = params.get("timeframe", [])
    limit_values = params.get("limit", ["400"])
    if len(tf_values) != 1 or len(limit_values) != 1 or tf_values[0] not in TIMEFRAMES:
        raise ValidationError("timeframe_or_limit_invalid")
    try:
        limit = int(limit_values[0])
    except ValueError as exc:
        raise ValidationError("limit_invalid") from exc
    if not 1 <= limit <= 1000:
        raise ValidationError("limit_out_of_range")
    return tf_values[0], limit


class Handler(BaseHTTPRequestHandler):
    server_version = "GoldXMReadOnlyRelay/0.1"

    def _reply(self, status: int, payload: dict) -> None:
        data = json.dumps(payload, separators=(",", ":")).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        if self.path == "/healthz":
            return self._reply(200, {"ok": True, "service": "read-only-xm-relay"})
        token = os.environ.get("XM_RELAY_READ_TOKEN", "")
        symbol = os.environ.get("XM_SYMBOL", "XAUUSD")
        if not token:
            return self._reply(503, {"error": "read_token_not_configured"})
        if self.headers.get("X-Forwarded-Proto", "").lower() != "https":
            return self._reply(400, {"error": "https_required"})
        supplied = self.headers.get("Authorization", "")
        if not hmac.compare_digest(supplied.encode(), ("Bearer " + token).encode()):
            return self._reply(401, {"error": "unauthorized"})
        parsed = urlparse(self.path)
        store: Store = self.server.store
        if parsed.path == "/v1/quote":
            quote = store.latest_quote(symbol)
            if quote is None:
                return self._reply(404, {"error": "quote_unavailable"})
            age = max(0, int(time.time() * 1000) - quote["time_msc"])
            if age > MAX_QUOTE_AGE_SECONDS * 1000:
                return self._reply(503, {"error": "quote_stale", "age_ms": age,
                                         "source": quote["source"]})
            return self._reply(200, {"quote": quote, "age_ms": age})
        if parsed.path == "/v1/candles":
            try:
                timeframe, limit = parse_candle_query(parsed.query)
            except ValidationError as exc:
                return self._reply(400, {"error": str(exc)})
            candles = store.candles(symbol, timeframe, limit)
            if not candles:
                return self._reply(404, {"error": "candles_unavailable"})
            return self._reply(200, {"symbol": symbol, "timeframe": timeframe,
                                     "source": "XM_MT5", "candles": candles})
        return self._reply(404, {"error": "not_found"})

    def do_POST(self):
        token = os.environ.get("XM_RELAY_TOKEN", "")
        symbol = os.environ.get("XM_SYMBOL", "XAUUSD")
        if not token:
            return self._reply(503, {"error": "relay_token_not_configured"})
        if self.headers.get("X-Forwarded-Proto", "").lower() != "https":
            return self._reply(400, {"error": "https_required"})
        supplied = self.headers.get("Authorization", "")
        expected = "Bearer " + token
        if not hmac.compare_digest(supplied.encode(), expected.encode()):
            return self._reply(401, {"error": "unauthorized"})
        routes = {"/v1/quote", "/v1/candles/batch", "/v1/candles"}
        if self.path not in routes:
            return self._reply(404, {"error": "not_found"})
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            return self._reply(400, {"error": "content_length_invalid"})
        if length < 1 or length > MAX_BODY:
            return self._reply(413, {"error": "body_size_invalid"})
        try:
            raw = self.rfile.read(length)
            message = validate_message(json.loads(raw), symbol)
            expected_type = {"/v1/quote": "quote", "/v1/candles/batch": "candle_batch",
                             "/v1/candles": "candle"}[self.path]
            if message["type"] != expected_type:
                raise ValidationError("route_type_mismatch")
            store: Store = self.server.store
            store.save(message)
            return self._reply(202, {"accepted": True, "type": message["type"],
                                     "symbol": symbol, "received_at": int(time.time())})
        except (json.JSONDecodeError, UnicodeDecodeError):
            return self._reply(400, {"error": "invalid_json"})
        except ValidationError as exc:
            return self._reply(422, {"error": str(exc)})
        except Exception:
            return self._reply(500, {"error": "internal_error"})

    def log_message(self, fmt, *args):
        # Avoid logging headers, payloads, or bearer tokens.
        super().log_message(fmt, *args)


def main():
    host = os.environ.get("XM_RELAY_BIND", "127.0.0.1")
    if host not in {"127.0.0.1", "::1", "localhost"}:
        raise SystemExit("Refusing non-loopback bind; terminate TLS at a trusted reverse proxy.")
    port = int(os.environ.get("XM_RELAY_PORT", "8765"))
    db_path = os.environ.get("XM_RELAY_DB", "xm-relay.sqlite3")
    server = ThreadingHTTPServer((host, port), Handler)
    server.store = Store(db_path)
    print(f"XM read-only relay listening on {host}:{port}; TLS proxy required")
    server.serve_forever()


if __name__ == "__main__":
    main()
