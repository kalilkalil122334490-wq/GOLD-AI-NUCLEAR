package com.goldainuclear.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private TextView price, status, source, spread, frameLabel, analysis;
    private CandleChartView chart;
    private String selectedFrame = "M1";
    private volatile boolean alive = true;

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }
    private TextView label(String value, int size, boolean bold, int color) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setPadding(dp(8), dp(8), dp(8), dp(8)); return t;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xFF101C2B);
        getWindow().setNavigationBarColor(0xFF101C2B);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(14), dp(12), dp(14), dp(12));
        root.setBackgroundColor(0xFF0B1420);
        root.addView(label("GOLD AI NUCLEAR", 23, true, 0xFFFFFFFF));
        root.addView(label("XAUUSD • LIVE REFERENCE FEED", 12, true, 0xFF9AA9B8));
        price = label("— — —", 34, true, 0xFFFFD166); root.addView(price);
        spread = label("Bid / Ask: waiting…", 13, false, 0xFFB8C4D0); root.addView(spread);
        status = label("Connecting to Biquote…", 13, true, 0xFFFFD166); root.addView(status);
        source = label("Source: not connected", 11, false, 0xFF9AA9B8); root.addView(source);

        HorizontalScrollView scroller = new HorizontalScrollView(this);
        LinearLayout frames = new LinearLayout(this); frames.setOrientation(LinearLayout.HORIZONTAL);
        for (String frame : BiquoteClient.FRAMES) {
            Button b = new Button(this); b.setText(frame); b.setTextSize(11);
            b.setOnClickListener(v -> { selectedFrame = frame; frameLabel.setText("TIMEFRAME • " + frame); worker.execute(this::refreshCandles); });
            frames.addView(b);
        }
        scroller.addView(frames); root.addView(scroller);
        frameLabel = label("TIMEFRAME • M1", 13, true, 0xFFFFFFFF); root.addView(frameLabel);
        chart = new CandleChartView(this);
        root.addView(chart, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(260)));
        root.addView(label("التحليل الفني المباشر • الإطار المختار", 16, true, 0xFFFFFFFF));
        analysis = label("بانتظار شموع صالحة للتحليل…", 13, false, 0xFFB8C4D0);
        root.addView(analysis);
        root.addView(label("التوصيات والصفقات المعلقة: WAIT حتى اكتمال توافق الأطر السبعة والتحقق من البيانات.", 13, true, 0xFFFFD166));
        root.addView(label("التوصيات المعلقة تنبيهات تحليلية فقط؛ لا ترسل أوامر إلى JustMarkets.", 11, false, 0xFF9AA9B8));
        root.addView(label("السعر مرجعي وقد يختلف عن سعر تنفيذ JustMarkets.", 11, false, 0xFF9AA9B8));
        ScrollView scroll = new ScrollView(this); scroll.addView(root); setContentView(scroll);

        worker.scheduleAtFixedRate(this::refreshQuote, 0, 5, TimeUnit.SECONDS);
        worker.scheduleAtFixedRate(this::refreshCandles, 0, 20, TimeUnit.SECONDS);
    }

    private void refreshQuote() {
        try {
            BiquoteClient.Quote q = BiquoteClient.quote();
            runOnUiThread(() -> {
                if (!alive) return;
                price.setText(String.format(Locale.US, "$%,.2f", q.mid()));
                spread.setText(String.format(Locale.US, "Bid %.2f  •  Ask %.2f  •  Spread %.3f", q.bid, q.ask, q.ask-q.bid));
                status.setText("CONNECTED • " + new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(q.timestamp*1000L)) + " UTC");
                status.setTextColor(0xFF28C89A);
                source.setText("Indicative source: " + q.source);
            });
        } catch (Exception e) {
            runOnUiThread(() -> { if (alive) { status.setText("FEED UNAVAILABLE • no fabricated price"); status.setTextColor(0xFFFF6577); } });
        }
    }

    private void refreshCandles() {
        final String frame = selectedFrame;
        try {
            java.util.List<BiquoteClient.Bar> bars = BiquoteClient.candles(frame);
            MarketSnapshot snapshot = MarketSnapshot.from(bars);
            runOnUiThread(() -> {
                if (alive && frame.equals(selectedFrame)) {
                    chart.setBars(bars);
                    chart.setSnapshot(snapshot);
                    analysis.setText(snapshot == null ? "بيانات غير كافية أو غير صالحة للتحليل." : snapshot.display());
                }
            });
        } catch (Exception e) {
            runOnUiThread(() -> { if (alive && frame.equals(selectedFrame)) status.setText("CANDLE FEED ERROR • " + e.getMessage()); });
        }
    }

    @Override protected void onDestroy() {
        alive = false; worker.shutdownNow(); super.onDestroy();
    }
}
