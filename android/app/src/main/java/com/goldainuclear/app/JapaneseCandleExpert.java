package com.goldainuclear.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Rule-based Japanese candlestick analyst for completed XAUUSD OHLC bars.
 * Patterns are descriptive evidence only; they never issue BUY/SELL orders. Expanded set is unit-tested.
 */
final class JapaneseCandleExpert {
    private JapaneseCandleExpert() {}

    static String analyze(List<XausSpotFeed.Candle> input, String timeframe, long nowSeconds) {
        long seconds = timeframeSeconds(timeframe);
        if (input == null || input.isEmpty() || seconds <= 0) {
            return heading(timeframe) + "\nلا توجد شموع OHLC كافية للتحليل.";
        }
        List<XausSpotFeed.Candle> bars = new ArrayList<>();
        boolean malformedOhlc = false;
        for (XausSpotFeed.Candle c : input) {
            if (c == null || c.timestamp <= 0 || c.timestamp + seconds > nowSeconds) continue;
            if (!valid(c)) { malformedOhlc = true; continue; }
            if (!bars.isEmpty() && c.timestamp <= bars.get(bars.size()-1).timestamp) continue;
            bars.add(c);
        }
        if (bars.isEmpty()) {
            return heading(timeframe) + (malformedOhlc
                ? "\nلا توجد شموع OHLC صالحة؛ تم رفض بيانات غير منطقية."
                : "\nبانتظار إغلاق أول شمعة مكتملة؛ لا نحلل الشمعة الجارية كإشارة مؤكدة.");
        }
        int n = bars.size();
        XausSpotFeed.Candle last = bars.get(n-1);
        double range = last.high-last.low;
        double body = Math.abs(last.close-last.open);
        double upper = last.high-Math.max(last.open,last.close);
        double lower = Math.min(last.open,last.close)-last.low;
        double bodyPct = body/range*100.0;
        double upperPct = upper/range*100.0;
        double lowerPct = lower/range*100.0;
        double closePosition = (last.close-last.low)/range*100.0;
        String trend = trend(bars, n-1);
        List<String> patterns = new ArrayList<>();
        String confirmation = "انتظر إغلاق الشمعة التالية وتأكيد الاتجاه؛ لا دخول من نموذج منفرد.";
        String invalidation = "يبطل الوصف الفني إذا كسر السعر قاع/قمة النموذج بإغلاق شمعة مؤكدة.";
        if (n >= 3) {
            XausSpotFeed.Candle a=bars.get(n-3), b=bars.get(n-2), c=last;
            double ar=a.high-a.low, br=b.high-b.low;
            boolean priorDown=a.close<a.open && b.close<b.open;
            boolean priorUp=a.close>a.open && b.close>b.open;
            boolean smallMiddle=br>0 && Math.abs(b.close-b.open)/br<0.35;
            if (priorDown && smallMiddle && c.close>c.open && c.close>(a.open+a.close)/2.0)
                patterns.add("نجمة صباحية محتملة (نموذج ثلاثي)");
            if (priorUp && smallMiddle && c.close<c.open && c.close<(a.open+a.close)/2.0)
                patterns.add("نجمة مسائية محتملة (نموذج ثلاثي)");
            boolean threeBull=a.close>a.open && b.close>b.open && c.close>c.open
                && b.close>a.close && c.close>b.close
                && (a.close-a.open)/ar>=0.45 && (b.close-b.open)/br>=0.45
                && (c.close-c.open)/range>=0.45;
            boolean threeBear=a.close<a.open && b.close<b.open && c.close<c.open
                && b.close<a.close && c.close<b.close
                && (a.open-a.close)/ar>=0.45 && (b.open-b.close)/br>=0.45
                && (c.open-c.close)/range>=0.45;
            if (threeBull) patterns.add("ثلاثة جنود بيض محتملون (نموذج ثلاثي)");
            if (threeBear) patterns.add("ثلاثة غربان سود محتملة (نموذج ثلاثي)");
        }
        if (n >= 2) {
            XausSpotFeed.Candle prev=bars.get(n-2);
            boolean prevBear=prev.close<prev.open, prevBull=prev.close>prev.open;
            boolean bull=last.close>last.open, bear=last.close<last.open;
            if(prevBear && bull && last.open<=prev.close && last.close>=prev.open)
                patterns.add("ابتلاع شرائي محتمل (نموذج ثنائي)");
            if(prevBull && bear && last.open>=prev.close && last.close<=prev.open)
                patterns.add("ابتلاع بيعي محتمل (نموذج ثنائي)");
            double prevBody=Math.abs(prev.close-prev.open);
            double lastBody=Math.abs(last.close-last.open);
            if(prevBear && bull && last.open>=prev.close && last.close<=prev.open
                && lastBody<prevBody)
                patterns.add("هارامي شرائي محتمل (نموذج ثنائي)");
            if(prevBull && bear && last.open<=prev.close && last.close>=prev.open
                && lastBody<prevBody)
                patterns.add("هارامي بيعي محتمل (نموذج ثنائي)");
            double prevMid=(prev.open+prev.close)/2.0;
            if(prevBear && bull && last.open<prev.low && last.close>prevMid && last.close<prev.open)
                patterns.add("خط اختراق شرائي محتمل (Piercing Line)");
            if(prevBull && bear && last.open>prev.high && last.close<prevMid && last.close>prev.open)
                patterns.add("سحابة داكنة محتملة (Dark Cloud Cover)");
            double twinTolerance=Math.max(0.01,Math.max(prev.high-prev.low,range)*0.05);
            if(Math.abs(last.low-prev.low)<=twinTolerance && prevBear && bull)
                patterns.add("قاع ملاقط محتمل (Tweezer Bottom)");
            if(Math.abs(last.high-prev.high)<=twinTolerance && prevBull && bear)
                patterns.add("قمة ملاقط محتملة (Tweezer Top)");
        }
        if(bodyPct<=10.0) patterns.add("دوجي: تردد وتقارب الافتتاح والإغلاق");
        if(bodyPct>0 && lower>=body*2.0 && upper<=Math.max(body*0.5,range*0.08) && closePosition>=60.0)
            patterns.add("مطرقة محتملة: ظل سفلي طويل وإغلاق قرب أعلى النطاق");
        if(bodyPct>0 && upper>=body*2.0 && lower<=Math.max(body*0.5,range*0.08) && closePosition<=40.0)
            patterns.add("شهاب/مطرقة مقلوبة محتملة: ظل علوي طويل وإغلاق منخفض");
        if(patterns.isEmpty()) patterns.add("لا يظهر نموذج كلاسيكي قوي ضمن القواعد الحالية");
        if(trend.equals("هبوط") && containsAny(patterns,"مطرقة","نجمة صباحية","ابتلاع شرائي"))
            confirmation="النموذج ذو ميل ارتدادي داخل سياق هابط؛ يلزم إغلاق صاعد لاحق واختراق قمة النموذج.";
        else if(trend.equals("صعود") && containsAny(patterns,"شهاب","نجمة مسائية","ابتلاع بيعي"))
            confirmation="النموذج ذو ميل انعكاسي داخل سياق صاعد؛ يلزم إغلاق هابط لاحق وكسر قاع النموذج.";
        return heading(timeframe)
            + "\nالشموع المكتملة المتاحة: " + bars.size()
            + "\nآخر شمعة مغلقة • " + trend + " سابق"
            + "\nOHLC: O " + f(last.open) + " | H " + f(last.high)
            + " | L " + f(last.low) + " | C " + f(last.close)
            + "\nالجسم: " + f(body) + " (" + p(bodyPct) + "%)"
            + " • الظل العلوي: " + f(upper) + " (" + p(upperPct) + "%)"
            + " • الظل السفلي: " + f(lower) + " (" + p(lowerPct) + "%)"
            + "\nموضع الإغلاق داخل النطاق: " + p(closePosition) + "%"
            + "\nالنماذج: " + join(patterns)
            + "\nالتأكيد: " + confirmation
            + "\nالإبطال: " + invalidation;
    }

    private static boolean valid(XausSpotFeed.Candle c) {
        return finite(c.open)&&finite(c.high)&&finite(c.low)&&finite(c.close)
            && c.open>0&&c.high>0&&c.low>0&&c.close>0
            && c.high>=Math.max(c.open,c.close)
            && c.low<=Math.min(c.open,c.close)&&c.high>c.low;
    }
    private static boolean finite(double v){return !Double.isNaN(v)&&!Double.isInfinite(v);}
    private static String trend(List<XausSpotFeed.Candle> bars,int end) {
        if(end<3)return "غير محدد";
        double first=bars.get(end-3).close, last=bars.get(end-1).close;
        double delta=last-first;
        double threshold=Math.max(0.01,first*0.00005);
        return delta>threshold?"صعود":delta< -threshold?"هبوط":"عرضي";
    }
    private static boolean containsAny(List<String> values,String... words){
        for(String value:values)for(String word:words)if(value.contains(word))return true;
        return false;
    }
    private static String heading(String tf){return "خبير الشموع اليابانية • "+(tf==null?"":tf);}
    private static String f(double v){return String.format(Locale.US,"%.2f",v);}
    private static String p(double v){return String.format(Locale.US,"%.1f",v);}
    private static String join(List<String> values){
        StringBuilder b=new StringBuilder();
        for(String v:values){if(b.length()>0)b.append("؛ ");b.append(v);}
        return b.toString();
    }
    private static long timeframeSeconds(String tf){
        if(tf==null)return 0;
        switch(tf){case "M1":return 60;case "M5":return 300;case "M15":return 900;
            case "M30":return 1800;case "H1":return 3600;case "H4":return 14400;
            case "D1":return 86400;default:return 0;}
    }
}
