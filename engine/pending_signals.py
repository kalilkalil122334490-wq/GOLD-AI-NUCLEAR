"""Rule-based pending XAUUSD setup proposals and lifecycle validation.

These are analytical alerts only. They do not place broker orders. A pending
setup is activated only by a fresh bid/ask quote crossing its trigger level.
"""
from __future__ import annotations

from dataclasses import dataclass, replace
from typing import Sequence

from .analysis import Candle, atr


@dataclass(frozen=True)
class PendingSignal:
    signal_type: str
    direction: str
    entry: float
    stop_loss: float
    take_profit_1: float
    take_profit_2: float
    take_profit_3: float
    issued_at: int
    expires_at: int
    status: str
    rationale: str
    source_timeframe: str = "M15"


def propose_pending_signals(
    candles: Sequence[Candle],
    *,
    bias: str,
    reference_price: float,
    now_timestamp: int,
    timeframe: str = "M15",
    validity_seconds: int = 3600,
    min_distance_atr: float = 0.05,
    max_distance_atr: float = 3.0,
) -> tuple[PendingSignal, ...]:
    """Propose breakout/retest setups only when levels and volatility are valid.

    BUY bias yields BUY STOP above the recent range and BUY LIMIT at a
    confirmed support candidate. SELL bias mirrors these levels. The function
    never fabricates a setup if a level is missing or too close/far away.
    """
    direction = bias.strip().upper()
    if direction not in {"BUY", "SELL"}:
        return ()
    if len(candles) < 35:
        return ()
    if now_timestamp <= 0 or validity_seconds <= 0 or reference_price <= 0:
        return ()
    for candle in candles:
        candle.validate()
    if any(b.timestamp <= a.timestamp for a, b in zip(candles, candles[1:])):
        return ()
    if candles[-1].timestamp > now_timestamp:
        return ()
    volatility = atr(candles, 14)
    if volatility is None or volatility <= 0:
        return ()

    recent = list(candles[-20:])
    recent_high = max(c.high for c in recent[:-1])
    recent_low = min(c.low for c in recent[:-1])
    retest_high = max(c.high for c in candles[-6:-1])
    retest_low = min(c.low for c in candles[-6:-1])
    buffer = max(volatility * 0.10, reference_price * 0.00005)
    issued = now_timestamp
    expires = issued + validity_seconds
    candidates: list[PendingSignal] = []

    def add(kind: str, entry: float, rationale: str) -> None:
        distance = abs(entry - reference_price)
        if distance < volatility * min_distance_atr or distance > volatility * max_distance_atr:
            return
        risk = max(volatility * 1.25, abs(entry) * 0.0003)
        if direction == "BUY":
            stop = entry - risk
            tps = (entry + risk, entry + 2 * risk, entry + 3 * risk)
        else:
            stop = entry + risk
            tps = (entry - risk, entry - 2 * risk, entry - 3 * risk)
        candidates.append(PendingSignal(
            kind, direction, round(entry, 5), round(stop, 5),
            *(round(x, 5) for x in tps), issued, expires, "PENDING",
            rationale, timeframe.upper(),
        ))

    if direction == "BUY":
        add("BUY_STOP", max(recent_high, reference_price) + buffer, "اختراق أعلى نطاق آخر 19 شمعة؛ ينتظر تأكيد السعر.")
        add("BUY_LIMIT", retest_low + volatility * 0.15, "إعادة اختبار منطقة دعم قريبة؛ لا يتفعل قبل وصول السعر.")
    else:
        add("SELL_STOP", min(recent_low, reference_price) - buffer, "كسر أسفل نطاق آخر 19 شمعة؛ ينتظر تأكيد السعر.")
        add("SELL_LIMIT", retest_high - volatility * 0.15, "إعادة اختبار منطقة مقاومة قريبة؛ لا يتفعل قبل وصول السعر.")
    return tuple(candidates)


def update_pending_signal(
    signal: PendingSignal,
    *,
    bid: float,
    ask: float,
    now_timestamp: int,
) -> PendingSignal:
    """Advance a pending setup using a live quote; terminal states stay terminal."""
    if signal.status != "PENDING":
        return signal
    if now_timestamp >= signal.expires_at:
        return replace(signal, status="EXPIRED")
    if bid <= 0 or ask < bid or now_timestamp < signal.issued_at:
        return replace(signal, status="CANCELLED", rationale=signal.rationale + " بيانات السعر غير صالحة.")
    # Invalidation takes precedence over activation to avoid activating a broken idea.
    if signal.direction == "BUY" and bid <= signal.stop_loss:
        return replace(signal, status="CANCELLED", rationale=signal.rationale + " بطل السيناريو قبل التفعيل.")
    if signal.direction == "SELL" and ask >= signal.stop_loss:
        return replace(signal, status="CANCELLED", rationale=signal.rationale + " بطل السيناريو قبل التفعيل.")

    triggered = (
        (signal.signal_type == "BUY_STOP" and ask >= signal.entry) or
        (signal.signal_type == "BUY_LIMIT" and bid <= signal.entry) or
        (signal.signal_type == "SELL_STOP" and bid <= signal.entry) or
        (signal.signal_type == "SELL_LIMIT" and ask >= signal.entry)
    )
    return replace(signal, status="TRIGGERED") if triggered else signal
