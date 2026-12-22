package com.goldainuclear.app;

import java.util.List;
import java.util.Locale;

/** Conservative single-frame diagnostics. It deliberately does not issue trade signals. */
final class MarketSnapshot {
    final double support, resistance, ema20, ema50, rsi14;
    final String trend, pattern;
    final int candles;

    private MarketSnapshot(double support, double resistance, double ema20, double ema50,
                           double rsi14, String trend, String pattern, int candles) {
        this.support = support; this.resistance = resistance; this.ema20 = ema20;
        this.ema50 = ema50; this.rsi14 = rsi14; this.trend = trend;
        this.pattern = pattern; this.candles = candles;
    }

    static MarketSnapshot from(List<BiquoteClient.Bar> bars) {
        if (bars == null || bars.size() < BiquoteClient.MIN_CANDLES) return null;
        int n = bars.size();
        double support = Double.POSITIVE_INFINITY, resistance = Double.NEGATIVE_INFINITY;
        for (int i = Math.max(0, n - 30); i < n; i++) {
            BiquoteClient.Bar b = bars.get(i);
            if (!(b.low > 0 && b.high >= b.low && b.open > 0 && b.close > 0)) return null;
            support = Math.min(support, b.low);
            resistance = Math.max(resistance, b.high);
        }
        double e20 = ema(bars, 20), e50 = ema(bars, 50);
        double rsi = rsi(bars, 14);
        String trend = e20 > e50 ? "صاعد" : e20 < e50 ? "هابط" : "محايد";
        BiquoteClient.Bar a = bars.get(n - 2), z = bars.get(n - 1);
        String pattern = "لا يوجد نموذج واضح";
        double body = Math.abs(z.close - z.open);
        double range = z.high - z.low;
        if (range > 0 && body / range < 0.10) pattern = "شمعة دوجي محتملة";
        else if (z.close > z.open && a.close < a.open &&
                z.open <= a.close && z.close >= a.open) pattern = "ابتلاع شرائي محتمل";
        else if (z.close < z.open && a.close > a.open &&
                z.open >= a.close && z.close <= a.open) pattern = "ابتلاع بيعي محتمل";
        return new MarketSnapshot(support, resistance, e20, e50, rsi, trend, pattern, n);
    }

    private static double ema(List<BiquoteClient.Bar> bars, int period) {
        double value = bars.get(0).close, alpha = 2.0 / (period + 1.0);
        for (int i = 1; i < bars.size(); i++)
            value = bars.get(i).close * alpha + value * (1.0 - alpha);
        return value;
    }

    private static double rsi(List<BiquoteClient.Bar> bars, int period) {
        double gains = 0, losses = 0;
        for (int i = bars.size() - period; i < bars.size(); i++) {
            double d = bars.get(i).close - bars.get(i - 1).close;
            if (d > 0) gains += d; else losses -= d;
        }
        if (losses == 0) return gains == 0 ? 50 : 100;
        double rs = (gains / period) / (losses / period);
        return 100.0 - (100.0 / (1.0 + rs));
    }

    String display() {
        return String.format(Locale.US,
                "اتجاه %s  •  EMA20 %.2f / EMA50 %.2f\nRSI14 %.1f  •  دعم %.2f  •  مقاومة %.2f\n%s  •  %d شمعة",
                trend, ema20, ema50, rsi14, support, resistance, pattern, candles);
    }
}
