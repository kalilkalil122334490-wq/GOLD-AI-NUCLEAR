package com.goldainuclear.app;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    private static final String CHANNEL_ID = "gold_signals";
    private static final int NOTIFICATION_PERMISSION_REQUEST = 41;
    private static final long SIGNAL_VALIDITY_MS = 60L * 60L * 1000L;

    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private final ScheduledExecutorService analysisWorker = Executors.newSingleThreadScheduledExecutor();
    private TextView price, status, source, spread, frameLabel, analysis, recommendation, consensus;
    private CandleChartView chart;
    private volatile String selectedFrame = "M1";
    private volatile boolean alive = true;
    private String activeSignal = "WAIT";
    private long signalIssuedAt = 0L;
    private String consensusBaseText = "لم يكتمل فحص الأطر بعد.";
    private TextView pending;
    private final List<PendingSignalEngine.Signal> pendingSignals = new ArrayList<>();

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
        createNotificationChannel();
        requestNotificationPermissionIfNeeded();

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
            b.setOnClickListener(v -> {
                selectedFrame = frame;
                frameLabel.setText("TIMEFRAME • " + frame);
                worker.execute(this::refreshCandles);
            });
            frames.addView(b);
        }
        scroller.addView(frames); root.addView(scroller);
        frameLabel = label("TIMEFRAME • M1", 13, true, 0xFFFFFFFF); root.addView(frameLabel);
        chart = new CandleChartView(this);
        root.addView(chart, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(260)));
        root.addView(label("التحليل الفني للإطار المختار", 16, true, 0xFFFFFFFF));
        analysis = label("بانتظار شموع صالحة للتحليل…", 13, false, 0xFFB8C4D0);
        root.addView(analysis);

        root.addView(label("التوصية متعددة الأطر", 18, true, 0xFFFFFFFF));
        recommendation = label("WAIT • بانتظار اكتمال بيانات الأطر السبعة", 18, true, 0xFFFFD166);
        root.addView(recommendation);
        consensus = label("لم يكتمل فحص الأطر بعد.", 13, false, 0xFFB8C4D0);
        root.addView(consensus);
        root.addView(label("التوصيات المعلقة", 18, true, 0xFFFFFFFF));
        pending = label("لا توجد مستويات معلقة صالحة حالياً.", 13, false, 0xFFB8C4D0);
        root.addView(pending);
        root.addView(label("صلاحية الإشارة 60 دقيقة تقديرياً عند صدورها، مع وقت تركيا والعدّاد. لا توجد توصية عند نقص البيانات أو تعارضها.", 12, false, 0xFF9AA9B8));
        root.addView(label("التوصيات تنبيهات تحليلية فقط؛ لا ترسل أوامر إلى JustMarkets. السعر مرجعي وقد يختلف عن سعر التنفيذ.", 11, false, 0xFF9AA9B8));
        ScrollView scroll = new ScrollView(this); scroll.addView(root); setContentView(scroll);

        worker.scheduleAtFixedRate(this::refreshQuote, 0, 5, TimeUnit.SECONDS);
        worker.scheduleAtFixedRate(this::refreshCandles, 0, 20, TimeUnit.SECONDS);
        worker.scheduleAtFixedRate(() -> runOnUiThread(this::updateSignalCard), 0, 1, TimeUnit.MINUTES);
        analysisWorker.scheduleAtFixedRate(this::refreshConsensus, 15, 5, TimeUnit.MINUTES);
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
                updatePendingSignals(q.bid, q.ask, System.currentTimeMillis());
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
            runOnUiThread(() -> {
                if (alive && frame.equals(selectedFrame))
                    analysis.setText("تعذر تحديث " + frame + ": " + e.getMessage());
            });
        }
    }

    private void refreshConsensus() {
        MultiTimeframeAnalysis.Result result = MultiTimeframeAnalysis.analyze();
        boolean directionChanged = !result.direction.equals(activeSignal);
        List<PendingSignalEngine.Signal> proposed = new ArrayList<>();
        if (("BUY".equals(result.direction) || "SELL".equals(result.direction)) &&
                (directionChanged || pendingSignals.isEmpty())) {
            try {
                BiquoteClient.Quote q = BiquoteClient.quote();
                List<BiquoteClient.Bar> m15 = BiquoteClient.candles("M15");
                proposed = PendingSignalEngine.propose(m15, result.direction, q.mid(),
                        System.currentTimeMillis());
            } catch (Exception ignored) {
                // No pending setup is shown when its own fresh quote/candles are unavailable.
            }
        }
        final List<PendingSignalEngine.Signal> nextPending = proposed;
        final boolean replacePending = directionChanged ||
                (("BUY".equals(result.direction) || "SELL".equals(result.direction)) && pendingSignals.isEmpty());
        runOnUiThread(() -> {
            if (!alive) return;
            if (replacePending) {
                pendingSignals.clear();
                pendingSignals.addAll(nextPending);
                renderPendingSignals();
            }
            consensusBaseText = result.display() + "\n" + result.reason;
            consensus.setText(consensusBaseText);
            if (!result.direction.equals(activeSignal)) {
                activeSignal = result.direction;
                if (activeSignal.equals("BUY") || activeSignal.equals("SELL")) {
                    signalIssuedAt = System.currentTimeMillis();
                    postSignalNotification(activeSignal, result.reason);
                } else {
                    signalIssuedAt = 0L;
                }
            }
            recommendation.setText(result.direction + " • " + result.reason);
            recommendation.setTextColor("BUY".equals(result.direction) ? 0xFF28C89A :
                    "SELL".equals(result.direction) ? 0xFFFF6577 : 0xFFFFD166);
            updateSignalCard();
        });
    }

    private void updatePendingSignals(double bid, double ask, long now) {
        for (PendingSignalEngine.Signal signal : pendingSignals) {
            if (PendingSignalEngine.update(signal, bid, ask, now)) {
                postSignalNotification(signal.type + " activated",
                        "تم تفعيل المستوى التحليلي عند " + String.format(Locale.US, "%.2f", signal.entry));
            }
        }
        renderPendingSignals();
    }

    private void renderPendingSignals() {
        if (pending == null) return;
        if (pendingSignals.isEmpty()) {
            pending.setText("لا توجد مستويات معلقة صالحة حالياً؛ لن يتم اختراع دخول.");
            return;
        }
        StringBuilder text = new StringBuilder();
        long now = System.currentTimeMillis();
        for (PendingSignalEngine.Signal signal : pendingSignals) {
            if (text.length() > 0) text.append("\n\n");
            text.append(signal.display(now));
        }
        pending.setText(text.toString());
    }

    private void updateSignalCard() {
        if (recommendation == null) return;
        if (!activeSignal.equals("BUY") && !activeSignal.equals("SELL")) return;
        long remaining = signalIssuedAt + SIGNAL_VALIDITY_MS - System.currentTimeMillis();
        if (remaining <= 0) {
            activeSignal = "WAIT";
            signalIssuedAt = 0L;
            recommendation.setText("WAIT • انتهت صلاحية الإشارة");
            recommendation.setTextColor(0xFFFFD166);
            return;
        }
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("Europe/Istanbul"));
        long seconds = remaining / 1000L;
        String countdown = String.format(Locale.US, "%02d:%02d:%02d",
                seconds / 3600L, (seconds % 3600L) / 60L, seconds % 60L);
        consensus.setText(consensusBaseText + "\nوقت الإشارة (تركيا): " +
                fmt.format(new Date(signalIssuedAt)) + " • المتبقي: " + countdown);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "Gold trading signals", NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription("تنبيهات تغير توصيات XAUUSD");
            NotificationManager manager = (NotificationManager)getSystemService(NOTIFICATION_SERVICE);
            manager.createNotificationChannel(channel);
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    NOTIFICATION_PERMISSION_REQUEST);
        }
    }

    private void postSignalNotification(String direction, String reason) {
        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID) : new Notification.Builder(this);
        Notification notification = builder
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setContentTitle("GOLD AI NUCLEAR • XAUUSD " + direction)
                .setContentText(reason + " • صلاحية تقديرية 60 دقيقة")
                .setAutoCancel(true)
                .setWhen(System.currentTimeMillis())
                .build();
        NotificationManager manager = (NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        manager.notify(701, notification);
    }

    @Override protected void onDestroy() {
        alive = false; worker.shutdownNow(); analysisWorker.shutdownNow();
        super.onDestroy();
    }
}
