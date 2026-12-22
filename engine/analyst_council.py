"""Twenty-specialist deterministic analyst council for XAUUSD.

These are transparent rule-based specialist modules, not twenty separate LLMs
or human experts. Each module emits BUY/SELL/NEUTRAL evidence; unavailable
inputs remain neutral. The council abstains when data is insufficient or
evidence is divided. No broker execution is performed here.
"""
from __future__ import annotations

from dataclasses import dataclass
from math import isfinite
from statistics import mean
from typing import Sequence

from .analysis import Candle, ema, rsi, atr, swing_points


@dataclass(frozen=True)
class AnalystVote:
    analyst_id: int
    name: str
    direction: str
    score: float
    reason: str


@dataclass(frozen=True)
class CouncilResult:
    direction: str
    confidence: float
    buy_weight: float
    sell_weight: float
    neutral_count: int
    votes: tuple[AnalystVote, ...]
    reasons: tuple[str, ...]
    warnings: tuple[str, ...]


NAMES = (
    "الاتجاه العام", "الاتجاه قصير المدى", "الشموع اليابانية",
    "الدعم والمقاومة", "خطوط الاتجاه", "فيبوناتشي",
    "RSI والزخم", "MACD والزخم", "المتوسطات EMA", "Bollinger والتذبذب",
    "قوة الاتجاه ADX", "ATR والمخاطر", "Stochastic",
    "السيولة", "الاختراقات الكاذبة", "العرض والطلب",
    "التوافق الزمني", "الأخبار الاقتصادية", "إدارة المخاطر",
    "السيناريوهات المستقبلية",
)


def _vote(i: int, direction: str, score: float, reason: str) -> AnalystVote:
    return AnalystVote(i, NAMES[i - 1], direction, max(0.0, min(1.0, score)), reason)


def analyze_council(candles: Sequence[Candle], *, timeframe: str = "M15",
                    min_confidence: float = 0.62) -> CouncilResult:
    """Run 20 specialist rule sets over one validated OHLC series.

    News, broker order-flow and cross-timeframe inputs are deliberately not
    fabricated: those specialists abstain until real context is supplied.
    """
    data = list(candles)
    if not 0.5 <= min_confidence <= 1:
        raise ValueError("min_confidence must be between 0.5 and 1")
    if len(data) < 60:
        return CouncilResult("WAIT", 0.0, 0.0, 0.0, 20, (), (),
                             ("يلزم 60 شمعة سليمة على الأقل؛ لا توجد توصية.",))
    for c in data:
        c.validate()
    if any(b.timestamp <= a.timestamp for a, b in zip(data, data[1:])):
        return CouncilResult("WAIT", 0.0, 0.0, 0.0, 20, (), (),
                             ("ترتيب الشموع غير صحيح؛ التحليل متوقف.",))
    if timeframe.upper() not in {"M1", "M5", "M15", "M30", "H1", "H4", "D1"}:
        raise ValueError("Unsupported timeframe")

    closes = [c.close for c in data]
    highs = [c.high for c in data]
    lows = [c.low for c in data]
    last = data[-1]
    votes: list[AnalystVote] = []

    def add(i: int, direction: str, score: float, reason: str) -> None:
        votes.append(_vote(i, direction, score, reason))

    e20, e50, e200 = ema(closes, 20), ema(closes, 50), ema(closes,  min(200, len(closes)))
    e9 = ema(closes, 9)
    momentum = rsi(closes, 14)
    volatility = atr(data, 14)

    # 1-2: trend horizons
    add(1, "BUY" if e50 and last.close > e50 and e20 > e50 else "SELL" if e50 and last.close < e50 and e20 < e50 else "NEUTRAL", .85, "ترتيب EMA20/50 والسعر")
    add(2, "BUY" if e9 and last.close > e9 and closes[-1] > closes[-4] else "SELL" if e9 and last.close < e9 and closes[-1] < closes[-4] else "NEUTRAL", .70, "اتجاه الحركة القصيرة")
    # 3: candle body / rejection
    body = last.close - last.open
    rng = max(last.high - last.low, 1e-12)
    if body / rng > .55: add(3, "BUY", .62, "شمعة صاعدة بجسم واضح")
    elif body / rng < -.55: add(3, "SELL", .62, "شمعة هابطة بجسم واضح")
    else: add(3, "NEUTRAL", 0, "لا يوجد نمط شمعة حاسم")
    # 4: nearest confirmed swing levels
    sh, sl = swing_points(data[-80:])
    resistance = sh[-1][1] if sh else None
    support = sl[-1][1] if sl else None
    if support and last.close > support and last.close - support < (volatility or 0) * 1.2: add(4, "BUY", .58, "السعر قريب من دعم مؤكد")
    elif resistance and resistance > last.close and resistance - last.close < (volatility or 0) * 1.2: add(4, "SELL", .58, "السعر قريب من مقاومة مؤكدة")
    else: add(4, "NEUTRAL", 0, "لا يوجد مستوى قريب صالح")
    # 5: linear slope of recent closes
    recent = closes[-20:]
    slope = (recent[-1] - recent[0]) / max(abs(recent[0]), 1e-9)
    add(5, "BUY" if slope > .001 else "SELL" if slope < -.001 else "NEUTRAL", .60, "ميل السعر خلال 20 شمعة")
    # 6: Fibonacci proximity to 38.2/50/61.8% retracement; direction is trend-dependent
    hi, lo = max(highs[-60:]), min(lows[-60:])
    span = hi - lo
    fibs = [hi - span * x for x in (.382, .5, .618)]
    near_fib = min(fibs, key=lambda p: abs(last.close - p)) if span else 0
    if span and abs(last.close - near_fib) <= span * .025:
        add(6, "BUY" if e20 and last.close >= e20 else "SELL", .55, "السعر قرب مستوى تصحيح فيبوناتشي")
    else: add(6, "NEUTRAL", 0, "لا يوجد تقارب واضح مع فيبوناتشي")
    # 7: RSI
    if momentum is not None and 52 <= momentum <= 68: add(7, "BUY", .72, f"RSI={momentum:.1f}")
    elif momentum is not None and 32 <= momentum <= 48: add(7, "SELL", .72, f"RSI={momentum:.1f}")
    else: add(7, "NEUTRAL", 0, f"RSI={momentum:.1f}" if momentum is not None else "RSI غير متاح")
    # 8: MACD-like EMA spread and acceleration
    macd_now = (ema(closes, 12) or 0) - (ema(closes, 26) or 0)
    macd_prev = (ema(closes[:-1], 12) or 0) - (ema(closes[:-1], 26) or 0)
    add(8, "BUY" if macd_now > 0 and macd_now > macd_prev else "SELL" if macd_now < 0 and macd_now < macd_prev else "NEUTRAL", .68, "تقارب/تباعد المتوسطات الأسية")
    # 9: moving averages
    add(9, "BUY" if e20 and e50 and e20 > e50 and last.close > e20 else "SELL" if e20 and e50 and e20 < e50 and last.close < e20 else "NEUTRAL", .78, "توافق السعر مع EMA20/50")
    # 10: Bollinger location
    mid = mean(closes[-20:])
    sd = (mean([(x-mid)**2 for x in closes[-20:]])) ** .5
    upper, lower = mid + 2*sd, mid - 2*sd
    add(10, "BUY" if last.close > mid and last.close < upper else "SELL" if last.close < mid and last.close > lower else "NEUTRAL", .55, "موقع السعر ضمن نطاق بولينجر")
    # 11: ADX is not inferred without directional movement smoothing; abstain.
    add(11, "NEUTRAL", 0, "ADX يحتاج تنفيذ DI/ADX الكامل؛ لا تخمين")
    # 12: ATR/risk regime
    atr_pct = (volatility or 0) / max(last.close, 1e-9)
    add(12, "NEUTRAL", 0, f"ATR={volatility:.5f}; يستخدم لتقدير المخاطر لا لاتجاه الصفقة" if volatility else "ATR غير متاح")
    # 13: stochastic oscillator
    lo14, hi14 = min(lows[-14:]), max(highs[-14:])
    stoch = 100 * (last.close - lo14) / max(hi14 - lo14, 1e-12)
    add(13, "BUY" if stoch < 20 and last.close > last.open else "SELL" if stoch > 80 and last.close < last.open else "NEUTRAL", .58, f"Stochastic={stoch:.1f}")
    # 14: tick volume proxy not institutional order flow
    vols = [c.volume for c in data[-21:-1]]
    if vols and mean(vols) > 0 and last.volume > mean(vols) * 1.5:
        add(14, "BUY" if body > 0 else "SELL" if body < 0 else "NEUTRAL", .50, "حجم ticks أعلى من متوسطه؛ ليس تدفق أوامر مركزي")
    else: add(14, "NEUTRAL", 0, "لا توجد زيادة حجم مؤكدة")
    # 15: false-breakout rejection at recent range
    prior_hi, prior_lo = max(highs[-21:-1]), min(lows[-21:-1])
    if last.high > prior_hi and last.close < prior_hi: add(15, "SELL", .66, "اختراق قمة ثم إغلاق أسفلها")
    elif last.low < prior_lo and last.close > prior_lo: add(15, "BUY", .66, "كسر قاع ثم إغلاق فوقه")
    else: add(15, "NEUTRAL", 0, "لا يوجد فخ سيولة مؤكد")
    # 16: supply/demand approximated by swing levels only
    add(16, "BUY" if support and abs(last.close-support) < (volatility or 0) else "SELL" if resistance and abs(resistance-last.close) < (volatility or 0) else "NEUTRAL", .52, "تقريب مناطق العرض/الطلب من القمم والقيعان")
    # 17: multi-timeframe agreement requires separate timeframe snapshots
    add(17, "NEUTRAL", 0, "بيانات الأطر الأخرى غير ممررة لهذا التحليل")
    # 18: external calendar/news is not connected
    add(18, "NEUTRAL", 0, "تقويم الأخبار غير متصل؛ لا يتم اختلاق أثر الأخبار")
    # 19: risk gate
    add(19, "NEUTRAL", 0, f"تقلب نسبي ATR/السعر={atr_pct:.4%}؛ يلزم تحقق السبريد والعقد لدى الوسيط")
    # 20: scenario engine needs validated multi-timeframe + event context
    add(20, "NEUTRAL", 0, "السيناريو المستقبلي ينتظر توافق الأطر ومحفزاً واضحاً")

    buy = sum(v.score for v in votes if v.direction == "BUY")
    sell = sum(v.score for v in votes if v.direction == "SELL")
    active = buy + sell
    neutral = sum(v.direction == "NEUTRAL" for v in votes)
    total = buy + sell
    confidence = max(buy, sell) / total if total else 0.0
    separation = abs(buy - sell) / total if total else 0.0
    direction = "WAIT"
    warnings: list[str] = []
    if active < 2.0:
        warnings.append("أدلة الاتجاه الفعالة قليلة.")
    elif confidence >= min_confidence and separation >= .25:
        direction = "BUY" if buy > sell else "SELL"
    else:
        warnings.append("أصوات المحللين متضاربة أو دون عتبة الثقة.")
    reasons = tuple(f"{v.name}: {v.reason}" for v in votes if v.direction == direction and direction != "WAIT")
    if neutral >= 10:
        warnings.append(f"{neutral} محللاً محايداً بسبب غياب بيانات لازمة؛ لا تُعامل كتصويت مؤيد.")
    return CouncilResult(direction, round(confidence, 3), round(buy, 3),
                         round(sell, 3), neutral, tuple(votes), reasons, tuple(warnings))
