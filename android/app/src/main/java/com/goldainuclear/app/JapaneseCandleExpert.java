package com.goldainuclear.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Explainable Japanese-candle reader. It reports evidence from completed,
 * structurally valid OHLC bars; it never creates a trade signal by itself.
 */
final class JapaneseCandleExpert {
    private JapaneseCandleExpert() {}

    static String analyze(List<XausSpotFeed.Candle> source, String timeframe) {
        if (source == null || source.size() < 3) {
            return "خبير الشموع اليابانية • " + safeTf(timeframe)
                + "\nبيانات غير كافية: نحتاج ثلاث شموع مكتملة على الأقل.\nالقرار: انتظار.";
        }
        List<XausSpotFeed.Candle> bars = new ArrayList<>();
        for (XausSpotFeed.Candle c : source) {
            if (valid(c) && (c.fullOhlc || c.samples >= 4)) bars.add(c);
        }
        if (bars.size() < 3) {
            return "خبير الشموع اليابانية • " + safeTf(timeframe)
                + "\nلا توجد ثلاث شموع OHLC مكتملة وموثوقة بعد. الشموع الجزئية مستبعدة.\nالقرار: انتظار.";
        }
        XausSpotFeed.Candle last = bars.get(bars.size() - 1);
        Geometry g = new Geometry(last);
        StringBuilder out = new StringBuilder("خبير الشموع اليابانية • ").append(safeTf(timeframe));
        out.append("\nآخر شمعة مكتملة: ").append(g.direction)
            .append(" • O ").append(price(last.open)).append(" / H ").append(price(last.high))
            .append(" / L ").append(price(last.low)).append(" / C ").append(price(last.close));
        out.append("\nالجسم: ").append(price(g.body)).append(" (").append(pct(g.bodyRatio))
            .append(" من المدى) • الظل العلوي: ").append(pct(g.upperRatio))
            .append(" • السفلي: ").append(pct(g.lowerRatio))
            .append("\nموقع الإغلاق داخل المدى: ").append(pct(g.closeLocation))
            .append(" • المدى: ").append(price(g.range));

        List<String> patterns = new ArrayList<>();
        String single = singlePattern(g);
        if (single != null) patterns.add(single);
        XausSpotFeed.Candle prev = bars.get(bars.size() - 2);
        Geometry p = new Geometry(prev);
        String two = twoPattern(p, g);
        if (two != null) patterns.add(two);
        if (bars.size() >= 3) {
            Geometry first = new Geometry(bars.get(bars.size() - 3));
            String three = threePattern(first, p, g);
            if (three != null) patterns.add(three);
        }
        out.append("\nالتعرّف: ");
        if (patterns.isEmpty()) out.append("لا يوجد نموذج كلاسيكي واضح في آخر ثلاث شموع.");
        else for (int i=0;i<patterns.size();i++) {
            if (i>0) out.append("؛ ");
            out.append(patterns.get(i));
        }
        out.append("\nقراءة السياق: ");
        if (g.closeLocation >= 0.80) out.append("الإغلاق قرب القمة ويُظهر سيطرة شرائية نسبية");
        else if (g.closeLocation <= 0.20) out.append("الإغلاق قرب القاع ويُظهر سيطرة بيعية نسبية");
        else out.append("الإغلاق في منتصف المدى تقريباً؛ لا توجد سيطرة حاسمة");
        out.append(".\nتنبيه: اسم الشمعة وحده لا يثبت انعكاساً؛ يلزم موقع دعم/مقاومة واتجاه الأطر الأخرى وتأكيد الشمعة التالية.");
        out.append("\nالقرار من خبير الشموع وحده: WAIT • لا يفتح صفقة مباشرة أو معلّقة.");
        return out.toString();
    }

    private static String singlePattern(Geometry g) {
        if (g.range <= 0) return null;
        if (g.bodyRatio <= 0.08) {
            if (g.upperRatio >= 0.35 && g.lowerRatio >= 0.35) return "دوجي طويل الأرجل: تردد واضح";
            if (g.upperRatio >= 0.65) return "دوجي شاهد القبر: رفض سعري من الأعلى محتمل";
            if (g.lowerRatio >= 0.65) return "دوجي اليعسوب: رفض سعري من الأسفل محتمل";
            return "دوجي: توازن/تردد";
        }
        if (g.lower >= g.body*2.0 && g.upper <= g.body*0.75 && g.closeLocation >= 0.55)
            return g.bullish ? "مطرقة صاعدة محتملة" : "رجل معلّق محتمل؛ يحتاج تأكيداً هابطاً";
        if (g.upper >= g.body*2.0 && g.lower <= g.body*0.75 && g.closeLocation <= 0.45)
            return g.bullish ? "مطرقة مقلوبة محتملة" : "نجمة شهاب محتملة";
        if (g.bodyRatio >= 0.88 && g.upperRatio <= 0.06 && g.lowerRatio <= 0.06)
            return g.bullish ? "ماروبوزو صاعد: جسم قوي وظلال ضئيلة" : "ماروبوزو هابط: جسم قوي وظلال ضئيلة";
        if (g.bodyRatio <= 0.30 && g.upperRatio >= 0.25 && g.lowerRatio >= 0.25)
            return "سبيننغ توب: تردد بين المشترين والبائعين";
        return null;
    }

    private static String twoPattern(Geometry a, Geometry b) {
        if (a.range <= 0 || b.range <= 0) return null;
        if (!a.bullish && b.bullish && b.open <= a.close && b.close >= a.open && b.body > a.body)
            return "ابتلاع شرائي: جسم الشمعة الحالية ابتلع جسم السابقة";
        if (a.bullish && !b.bullish && b.open >= a.close && b.close <= a.open && b.body > a.body)
            return "ابتلاع بيعي: جسم الشمعة الحالية ابتلع جسم السابقة";
        if (a.bodyRatio >= 0.45 && b.bodyRatio <= 0.35
                && b.high < Math.max(a.open,a.close) && b.low > Math.min(a.open,a.close))
            return "هارامي: انكماش الجسم داخل جسم الشمعة السابقة";
        return null;
    }

    private static String threePattern(Geometry a, Geometry b, Geometry c) {
        if (a.range <= 0 || b.range <= 0 || c.range <= 0) return null;
        double mid=(a.open+a.close)/2.0;
        if (!a.bullish && b.bodyRatio <= 0.30 && c.bullish && c.close > mid
                && c.close > b.close) return "نجمة صباحية محتملة (ثلاث شموع)";
        if (a.bullish && b.bodyRatio <= 0.30 && !c.bullish && c.close < mid
                && c.close < b.close) return "نجمة مسائية محتملة (ثلاث شموع)";
        return null;
    }

    private static boolean valid(XausSpotFeed.Candle c) {
        if (c == null || !finite(c.open) || !finite(c.high) || !finite(c.low) || !finite(c.close)) return false;
        return c.open > 0 && c.high >= Math.max(c.open,c.close)
            && c.low <= Math.min(c.open,c.close) && c.high > c.low;
    }
    private static boolean finite(double v) { return !Double.isNaN(v) && !Double.isInfinite(v); }
    private static String safeTf(String tf) { return tf == null ? "غير محدد" : tf; }
    private static String price(double v) { return String.format(Locale.US,"%.2f",v); }
    private static String pct(double v) { return String.format(Locale.US,"%.0f%%",v*100.0); }

    private static final class Geometry {
        final double open, high, low, close;
        final double body, upper, lower, range, bodyRatio, upperRatio, lowerRatio, closeLocation;
        final boolean bullish;
        final String direction;
        Geometry(XausSpotFeed.Candle c) {
            open=c.open; high=c.high; low=c.low; close=c.close;
            body=Math.abs(c.close-c.open);
            upper=c.high-Math.max(c.open,c.close);
            lower=Math.min(c.open,c.close)-c.low;
            range=c.high-c.low;
            bodyRatio=body/range; upperRatio=upper/range; lowerRatio=lower/range;
            closeLocation=(c.close-c.low)/range;
            bullish=c.close>=c.open;
            direction=bullish?"صاعدة":"هابطة";
        }
    }
}
