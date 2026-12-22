package com.goldainuclear.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Conservative seven-frame agreement gate. Missing data always means WAIT. */
final class MultiTimeframeAnalysis {
    static final class Result {
        final String direction, agreement, details, reason;
        final int completed, buy, sell, neutral;
        final double confidence;
        Result(String direction, String agreement, String details, String reason,
               int completed, int buy, int sell, int neutral, double confidence) {
            this.direction = direction; this.agreement = agreement; this.details = details;
            this.reason = reason; this.completed = completed; this.buy = buy;
            this.sell = sell; this.neutral = neutral; this.confidence = confidence;
        }
        String display() {
            return String.format(Locale.US,
                "التوافق: %s من 7 أطر\\n%s\\nالثقة الاتجاهية: %.0f%%\\n%s",
                completed, agreement, confidence * 100.0, details);
        }
    }

    private static final String[] FRAMES = BiquoteClient.FRAMES;
    private static final double[] WEIGHTS = {0.50, 0.75, 1.00, 1.15, 1.35, 1.60, 1.80};

    static Result analyze() {
        ExecutorService pool = Executors.newFixedThreadPool(7);
        List<Future<FrameResult>> futures = new ArrayList<>();
        try {
            for (String frame : FRAMES) {
                futures.add(pool.submit(new Callable<FrameResult>() {
                    @Override public FrameResult call() throws Exception {
                        List<BiquoteClient.Bar> bars = BiquoteClient.candles(frame);
                        MarketSnapshot s = MarketSnapshot.from(bars);
                        if (s == null) throw new Exception("insufficient candles");
                        BiquoteClient.Bar last = bars.get(bars.size() - 1);
                        String side = "WAIT";
                        if (s.ema20 > s.ema50 && last.close > s.ema20 &&
                                s.rsi14 >= 52.0 && s.rsi14 <= 68.0) side = "BUY";
                        else if (s.ema20 < s.ema50 && last.close < s.ema20 &&
                                s.rsi14 >= 32.0 && s.rsi14 <= 48.0) side = "SELL";
                        return new FrameResult(frame, side, bars.size(), s.rsi14);
                    }
                }));
            }

            List<FrameResult> results = new ArrayList<>();
            for (Future<FrameResult> f : futures) {
                results.add(f.get(22, TimeUnit.SECONDS));
            }
            int buys = 0, sells = 0, neutral = 0;
            double buyWeight = 0, sellWeight = 0;
            StringBuilder lines = new StringBuilder();
            for (int i = 0; i < results.size(); i++) {
                FrameResult r = results.get(i);
                if ("BUY".equals(r.side)) { buys++; buyWeight += WEIGHTS[i]; }
                else if ("SELL".equals(r.side)) { sells++; sellWeight += WEIGHTS[i]; }
                else neutral++;
                if (lines.length() > 0) lines.append("\\n");
                lines.append(r.frame).append(": ").append(r.side)
                     .append(" • RSI ").append(String.format(Locale.US, "%.1f", r.rsi))
                     .append(" • ").append(r.count).append(" شمعة");
            }
            double total = buyWeight + sellWeight;
            double confidence = total == 0 ? 0 : Math.max(buyWeight, sellWeight) / total;
            String direction = "WAIT";
            String reason = "التوافق غير كافٍ؛ لا توجد توصية تداول.";
            // Require 6/7 aligned, zero opposing frames, and strong weighted evidence.
            if (buys >= 6 && sells == 0 && confidence >= 0.70) {
                direction = "BUY"; reason = "توافق صاعد قوي عبر ستة أطر على الأقل.";
            } else if (sells >= 6 && buys == 0 && confidence >= 0.70) {
                direction = "SELL"; reason = "توافق هابط قوي عبر ستة أطر على الأقل.";
            }
            return new Result(direction, buys + " صاعد / " + sells + " هابط / " + neutral + " محايد",
                    lines.toString(), reason, 7, buys, sells, neutral, confidence);
        } catch (Exception e) {
            for (Future<FrameResult> f : futures) f.cancel(true);
            return new Result("WAIT", "بيانات غير مكتملة", "لم تكتمل قراءة الأطر السبعة.",
                    "WAIT: " + (e.getCause() == null ? e.getMessage() : e.getCause().getMessage()),
                    0, 0, 0, 7, 0);
        } finally {
            pool.shutdownNow();
        }
    }

    private static final class FrameResult {
        final String frame, side;
        final int count;
        final double rsi;
        FrameResult(String frame, String side, int count, double rsi) {
            this.frame = frame; this.side = side; this.count = count; this.rsi = rsi;
        }
    }
}
