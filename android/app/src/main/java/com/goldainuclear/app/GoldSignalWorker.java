package com.goldainuclear.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Background safety-net monitor. Android WorkManager periodic work has a
 * 15-minute minimum interval and is OS/battery scheduled; it is not tick-by-tick
 * monitoring. For prompt always-on alerts a secured remote push service is needed.
 */
public final class GoldSignalWorker extends Worker {
    private static final String BASE = "https://biquote.io/api";
    private static final String CHANNEL = "gold_signals";

    public GoldSignalWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull @Override public Result doWork() {
        try {
            JSONObject quote = getJson(BASE + "/XAUUSD?allowStale=false");
            long now = System.currentTimeMillis() / 1000L;
            String market = quote.optString("marketState", "unknown");
            long quoteTime = parseIso(quote.optString("timestamp", ""));
            double price = quote.optDouble("mid", Double.NaN);
            if (!"open".equalsIgnoreCase(market) || quote.optBoolean("stale", true)
                    || quote.optDouble("quoteAgeSeconds", 999999) > 120
                    || !finite(price) || price <= 0 || quoteTime <= 0
                    || quoteTime > now || now - quoteTime > 120) return Result.retry();

            List<XausSpotFeed.Candle> m1 = bars("M1", "1m");
            List<XausSpotFeed.Candle> m5 = bars("M5", "5m");
            List<XausSpotFeed.Candle> m15 = bars("M15", "15m");
            List<XausSpotFeed.Candle> m30 = bars("M30", "30m");
            List<XausSpotFeed.Candle> h1 = bars("H1", "1h");
            List<XausSpotFeed.Candle> h4 = bars("H4", "4h");
            List<XausSpotFeed.Candle> d1 = bars("D1", "1d");

            Context context = getApplicationContext();
            android.content.SharedPreferences prefs =
                    context.getSharedPreferences("gold_signal_history", Context.MODE_PRIVATE);
            // Resolve the same local shadow journal used by MainActivity, so the
            // background engine sees verified outcomes rather than hard-coded 0/0.
            int[] outcomes = updateOutcomeJournal(prefs, m1, System.currentTimeMillis());
            SampledSignalEngine.Result signal = SampledSignalEngine.consensus(
                    m1, m5, m15, m30, h1, h4, d1, price, quoteTime,
                    outcomes[0], outcomes[1]);
            String oldDirection = prefs.getString("last_direction", "WAIT");
            long oldExpiry = prefs.getLong("expires_at", 0L);
            long nowMs = System.currentTimeMillis();

            if ("BUY".equals(oldDirection) || "SELL".equals(oldDirection)) {
                if (oldExpiry > nowMs) {
                    boolean buy = "BUY".equals(oldDirection);
                    double oldStop = parseDouble(prefs.getString("active_stop", "NaN"));
                    boolean invalidated = finite(oldStop) && (buy ? price <= oldStop : price >= oldStop);
                    if (invalidated) {
                        prefs.edit().putString("last_direction", "WAIT").putLong("expires_at", 0L)
                                .putString("last_terminal_status", "INVALIDATED")
                                .putLong("invalidated_at", nowMs).apply();
                        post(context, "تم إبطال توصية " + oldDirection,
                                "وصل سعر الذهب إلى مستوى وقف الخسارة/الإبطال المحفوظ.");
                        return Result.success();
                    }
                    int highestHit = 0;
                    for (int targetIndex = 1; targetIndex <= 6; targetIndex++) {
                        double target = parseDouble(prefs.getString("active_target" + targetIndex, "NaN"));
                        boolean hit = finite(target) && (buy ? price >= target : price <= target);
                        if (hit && !prefs.getBoolean("target" + targetIndex + "_notified", false)) {
                            prefs.edit().putBoolean("target" + targetIndex + "_notified", true)
                                    .putLong("target" + targetIndex + "_at", nowMs).apply();
                            highestHit = targetIndex;
                        }
                    }
                    if (highestHit > 0) {
                        post(context, "تحقق TP" + highestHit + " • " + oldDirection,
                                "وصل سعر الذهب إلى الهدف " + highestHit
                                        + ". التوصية الأصلية ما زالت محفوظة؛ راقب الوقف والأهداف التالية.");
                    }
                    if (prefs.getBoolean("target6_notified", false)) {
                        prefs.edit().putString("last_direction", "WAIT").putLong("expires_at", 0L)
                                .putString("last_terminal_status", "TARGET6")
                                .putLong("target6_at", nowMs).apply();
                        post(context, "اكتملت أهداف توصية " + oldDirection,
                                "تم بلوغ TP6؛ انتهت متابعة هذه التوصية.");
                    }
                    return Result.success();
                }
                prefs.edit().putString("last_direction", "WAIT").putLong("expires_at", 0L)
                        .putString("last_terminal_status", "EXPIRED")
                        .putLong("expired_at", nowMs).apply();
                post(context, "انتهت صلاحية توصية " + oldDirection,
                        "انتهت مدة التوصية؛ لا تستخدم مستوياتها كدخول جديد.");
            }
            // A WAIT result must not prevent lifecycle checks above, but it must
            // never create a new entry notification.
            if (!"BUY".equals(signal.direction) && !"SELL".equals(signal.direction))
                return Result.success();

            long expiry = nowMs + 15L * 60L * 1000L;
            String detail = signal.detail + "\nالدخول الإرشادي: " + fmt(signal.entry)
                    + "\nوقف الخسارة: " + fmt(signal.stop)
                    + "\nالأهداف TP1–TP6: " + fmt(signal.target1) + " / " + fmt(signal.target2)
                    + " / " + fmt(signal.target3) + " / " + fmt(signal.target4)
                    + " / " + fmt(signal.target5) + " / " + fmt(signal.target6)
                    + "\nوقت الإصدار: " + turkeyTime(quoteTime)
                    + "\nالمصدر: Biquote استرشادي وليس سعراً تنفيذياً لدى XM/MT5.";
            prefs.edit().putString("last_direction", signal.direction).putLong("expires_at", expiry)
                    .putString("active_direction", signal.direction)
                    .putString("active_entry", Double.toString(signal.entry))
                    .putString("active_stop", Double.toString(signal.stop))
                    .putString("active_target1", Double.toString(signal.target1))
                    .putString("active_target2", Double.toString(signal.target2))
                    .putString("active_target3", Double.toString(signal.target3))
                    .putString("active_target4", Double.toString(signal.target4))
                    .putString("active_target5", Double.toString(signal.target5))
                    .putString("active_target6", Double.toString(signal.target6))
                    .putString("active_details", detail)
                    .putLong("active_issued_at", quoteTime * 1000L)
                    .putString("last_terminal_status", "ACTIVE")
                    .putBoolean("target1_notified", false).putBoolean("target2_notified", false)
                    .putBoolean("target3_notified", false).putBoolean("target4_notified", false)
                    .putBoolean("target5_notified", false).putBoolean("target6_notified", false).apply();
            post(context, "GOLD AI NUCLEAR • " + signal.direction,
                    "دخول " + fmt(signal.entry) + " • وقف " + fmt(signal.stop)
                            + " • الأهداف " + fmt(signal.target1) + " / " + fmt(signal.target2)
                            + " • صلاحية 15 دقيقة");
            return Result.success();
        } catch (Exception e) {
            return Result.retry();
        }
    }

    /** Updates pending shadow outcomes from completed M1 bars and returns
     * wins/losses for the exact strategy key used by the live probability gate.
     * Ambiguous candles and expired setups are excluded from the probability. */
    private static int[] updateOutcomeJournal(android.content.SharedPreferences prefs,
            List<XausSpotFeed.Candle> m1, long nowMs) {
        JSONArray journal;
        try { journal = new JSONArray(prefs.getString("outcome_journal", "[]")); }
        catch (Exception ignored) { journal = new JSONArray(); }
        int wins = 0, losses = 0;
        int end = Math.max(0, m1.size() - 1); // exclude the forming candle
        boolean changed = false;
        for (int i = 0; i < journal.length(); i++) {
            JSONObject item = journal.optJSONObject(i);
            if (item == null) continue;
            if ("PENDING".equals(item.optString("status"))) {
                String direction = item.optString("direction");
                double stop = item.optDouble("stop", Double.NaN);
                double target = item.optDouble("target1", Double.NaN);
                long createdQuote = item.optLong("created_quote_ts", 0L);
                String outcome = null;
                for (int j = 0; j < end; j++) {
                    XausSpotFeed.Candle candle = m1.get(j);
                    if (candle.timestamp <= createdQuote) continue;
                    boolean hitTarget = "BUY".equals(direction)
                            ? candle.high >= target : candle.low <= target;
                    boolean hitStop = "BUY".equals(direction)
                            ? candle.low <= stop : candle.high >= stop;
                    if (hitTarget && hitStop) { outcome = "AMBIGUOUS"; break; }
                    if (hitTarget) { outcome = "SUCCESS"; break; }
                    if (hitStop) { outcome = "FAILED"; break; }
                }
                if (outcome == null && nowMs - item.optLong("created", nowMs)
                        >= 15L * 60L * 1000L) outcome = "EXPIRED";
                if (outcome != null) {
                    try {
                        item.put("status", outcome);
                        item.put("resolved", nowMs);
                        changed = true;
                    } catch (Exception ignored) { }
                }
            }
            if (!TradeWinProbabilityGate.STRATEGY_KEY.equals(item.optString("strategy_key")))
                continue;
            String status = item.optString("status");
            if ("SUCCESS".equals(status)) wins++;
            else if ("FAILED".equals(status)) losses++;
        }
        if (changed) prefs.edit().putString("outcome_journal", journal.toString()).apply();
        return new int[]{wins, losses};
    }

    private static List<XausSpotFeed.Candle> bars(String frame, String interval) throws Exception {
        JSONObject json = getJson(BASE + "/XAUUSD/ohlc?interval=" + interval + "&limit=1000");
        JSONArray array = json.optJSONArray("bars");
        if (array == null) throw new IllegalStateException("Missing OHLC " + frame);
        List<XausSpotFeed.Candle> out = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject b = array.optJSONObject(i);
            if (b == null) continue;
            long ts = parseIso(b.optString("openTime", ""));
            double o = b.optDouble("open", Double.NaN), h = b.optDouble("high", Double.NaN);
            double l = b.optDouble("low", Double.NaN), c = b.optDouble("close", Double.NaN);
            if (ts > 0 && validOhlc(o, h, l, c))
                out.add(new XausSpotFeed.Candle(ts, o, h, l, c, 0, true));
        }
        Collections.sort(out, (a, b) -> Long.compare(a.timestamp, b.timestamp));
        return out;
    }

    private static JSONObject getJson(String address) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setRequestMethod("GET"); c.setConnectTimeout(9000); c.setReadTimeout(12000);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "GOLD-AI-NUCLEAR-Android/1.2");
        try {
            int status = c.getResponseCode();
            if (status != 200) throw new IllegalStateException("HTTP " + status);
            StringBuilder body = new StringBuilder();
            try (InputStream in = c.getInputStream();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
                String line; while ((line = reader.readLine()) != null) body.append(line);
            }
            return new JSONObject(body.toString());
        } finally { c.disconnect(); }
    }

    private static void post(Context context, String title, String message) {
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager manager = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL,
                    "تنبيهات توصيات الذهب", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("تنبيهات صوتية ومرئية لإشارات الذهب والأهداف ووقف الخسارة وانتهاء الصلاحية.");
            channel.enableVibration(true);
            channel.setVibrationPattern(new long[]{0,350,180,350});
            channel.enableLights(true);
            manager.createNotificationChannel(channel);
        }
        Intent intent = new Intent(context, MainActivity.class);
        PendingIntent pending = PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23
                        ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL) : new Notification.Builder(context);
        builder.setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title)
                .setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message))
                .setContentIntent(pending).setAutoCancel(true)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setDefaults(Notification.DEFAULT_ALL)
                .setOnlyAlertOnce(false)
                .setShowWhen(true);
        if (Build.VERSION.SDK_INT < 26) builder.setPriority(Notification.PRIORITY_MAX);
        manager.notify((int) (System.currentTimeMillis() & 0x7fffffff), builder.build());
    }

    private static long parseIso(String value) {
        if (value == null || value.trim().isEmpty()) return 0;
        String[] patterns = {"yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSSX", "yyyy-MM-dd'T'HH:mm:ssX"};
        for (String pattern : patterns) try {
            SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            ParsePosition p = new ParsePosition(0);
            Date d = f.parse(value, p);
            if (d != null && p.getIndex() == value.length()) return d.getTime() / 1000L;
        } catch (Exception ignored) { }
        return 0;
    }

    private static String turkeyTime(long seconds) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("Europe/Istanbul"));
        return f.format(new Date(seconds * 1000L)) + " • توقيت تركيا";
    }
    private static String fmt(double value) { return String.format(Locale.US, "%.2f", value); }
    private static double parseDouble(String s) {
        try { return Double.parseDouble(s); } catch (Exception e) { return Double.NaN; }
    }
    private static boolean finite(double v) { return !Double.isNaN(v) && !Double.isInfinite(v); }
    private static boolean validOhlc(double o, double h, double l, double c) {
        return finite(o) && finite(h) && finite(l) && finite(c) && l > 0
                && h >= l && o >= l && o <= h && c >= l && c <= h;
    }
}
