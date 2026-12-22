package com.goldainuclear.app;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Free XAUS spot quote collector. Samples are stored locally and aggregated into
 * observed-price bars. They are NOT exchange OHLC candles: highs/lows only reflect
 * sampled quotes, so the UI and signal engine must retain that limitation.
 */
final class XausSpotFeed {
    static final long POLL_MS = 30_000L;
    private static final String ENDPOINT = "https://xaus.com/api/v1/spot?compact=1";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static final class Candle {
        final long timestamp;
        final double open, high, low, close;
        final int samples;
        Candle(long timestamp, double open, double high, double low, double close, int samples) {
            this.timestamp = timestamp;
            this.open = open; this.high = high; this.low = low; this.close = close;
            this.samples = samples;
        }
    }

    static final class Snapshot {
        final double price;
        final long timestamp;
        final String source;
        final List<Candle> candles;
        Snapshot(double price, long timestamp, List<Candle> candles) {
            this.price = price; this.timestamp = timestamp;
            this.source = "XAUS XAU/USD spot • free indicative mid-price • 30s samples";
            this.candles = candles;
        }
    }

    interface Callback { void onUpdate(Snapshot snapshot, String error); }

    private final Store store;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Callback callback;
    private String timeframe = "M1";
    private boolean running = false;
    private boolean requestInFlight = false;
    private boolean historyLoaded = false;
    private long lastHistoryAttempt = 0;
    private int failures = 0;

    XausSpotFeed(Context context) { store = new Store(context.getApplicationContext()); }

    void start(String selectedTimeframe, Callback listener) {
        timeframe = selectedTimeframe;
        callback = listener;
        if (running) { publishStored(); return; }
        running = true;
        poll();
    }

    void setTimeframe(String selectedTimeframe) {
        timeframe = selectedTimeframe;
    }

    List<Candle> getCandles(String selectedTimeframe) {
        return store.aggregate(selectedTimeframe);
    }

    void stop() {
        running = false;
        handler.removeCallbacks(pollTask);
    }

    private final Runnable pollTask = this::poll;

    private void poll() {
        if (!running || requestInFlight) return;
        requestInFlight = true;
        IO.execute(() -> {
            Snapshot snapshot = null;
            String error = null;
            try {
                long nowSeconds=System.currentTimeMillis()/1000L;
                if (!historyLoaded && nowSeconds-lastHistoryAttempt>=300) {
                    lastHistoryAttempt=nowSeconds;
                    try { historyLoaded=importIntradayHistory(); } catch (Exception ignored) { /* live quote remains usable */ }
                }
                JSONObject json = getJson(ENDPOINT);
                JSONObject state = json.optJSONObject("data_state");
                if (state == null || !"fresh".equalsIgnoreCase(state.optString("status")))
                    throw new IllegalStateException("XAUS spot feed is stale or unavailable");
                if (state.optDouble("age_seconds", 999999) > 120)
                    throw new IllegalStateException("XAUS spot quote is older than 120 seconds");
                if (json.optBoolean("stale", false))
                    throw new IllegalStateException("XAUS returned a stale cached price");
                double price = json.optDouble("spot_usd_oz", Double.NaN);
                if (!finite(price) || price <= 0)
                    throw new IllegalStateException("XAUS spot price is missing or invalid");
                String timeText = json.optString("price_as_of",
                    state.optString("as_of", json.optString("updated_at", "")));
                long timestamp = parseIso(timeText);
                long now = System.currentTimeMillis() / 1000L;
                if (timestamp <= 0 || timestamp > now || now - timestamp > 120)
                    throw new IllegalStateException("XAUS quote timestamp is stale or invalid");
                store.add(timestamp, price);
                // Precompute all supported frames on the feed worker, never on the UI thread.
                for (String frame : new String[]{"M1","M5","M15","M30","H1","H4","D1"})
                    store.aggregate(frame);
                snapshot = new Snapshot(price, timestamp, store.aggregate(timeframe));
            } catch (Exception ex) {
                error = ex.getMessage() == null ? "XAUS feed unavailable" : ex.getMessage();
            }
            final Snapshot result = snapshot;
            final String failure = error;
            MAIN.post(() -> {
                requestInFlight = false;
                if (result != null) failures = 0; else failures = Math.min(6, failures + 1);
                if (callback != null && running) callback.onUpdate(result, failure);
                if (running) {
                    long delay = result != null ? POLL_MS : Math.min(300_000L, POLL_MS * (1L << failures));
                    handler.postDelayed(pollTask, delay);
                }
            });
        });
    }

    private void publishStored() {
        if (callback == null) return;
        List<Candle> candles = store.aggregate(timeframe);
        if (candles.isEmpty()) return;
        Candle last = candles.get(candles.size() - 1);
        callback.onUpdate(new Snapshot(last.close, last.timestamp, candles),
            "عرض آخر عينة محفوظة؛ بانتظار تأكيد السعر الحي");
    }

    private boolean importIntradayHistory() throws Exception {
        JSONObject json=getJson("https://xaus.com/api/v1/intraday?symbol=xau&hours=48");
        JSONObject state=json.optJSONObject("data_state");
        if(state==null || !"fresh".equalsIgnoreCase(state.optString("status")) ||
            state.optDouble("age_seconds",999999)>600) return false;
        org.json.JSONArray points=json.optJSONArray("points");
        if(points==null || points.length()<100) return false;
        List<long[]> times=new ArrayList<>();
        List<Double> prices=new ArrayList<>();
        long previous=0, now=System.currentTimeMillis()/1000L;
        for(int i=0;i<points.length();i++) {
            JSONObject point=points.optJSONObject(i);
            if(point==null) continue;
            long ts=point.optLong("t",0);
            double price=point.optDouble("p",Double.NaN);
            if(ts<=previous || ts>now || !finite(price) || price<=0) continue;
            previous=ts; times.add(new long[]{ts}); prices.add(price);
        }
        if(times.size()<100) return false;
        long latest=times.get(times.size()-1)[0];
        if(now-latest>900) return false;
        store.addBatch(times,prices);
        return true;
    }

    private static JSONObject getJson(String address) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(10000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "GOLD-AI-NUCLEAR-Android/1.0");
        try {
            int status = connection.getResponseCode();
            if (status != 200) throw new IllegalStateException("XAUS HTTP " + status);
            StringBuilder body = new StringBuilder();
            try (InputStream input = connection.getInputStream();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(input, "UTF-8"))) {
                String line;
                while ((line = reader.readLine()) != null) body.append(line);
            }
            return new JSONObject(body.toString());
        } finally {
            connection.disconnect();
        }
    }

    private static long parseIso(String value) {
        if (value == null || value.trim().isEmpty()) return 0;
        String[] patterns = {"yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSX", "yyyy-MM-dd'T'HH:mm:ssX"};
        for (String pattern : patterns) {
            try {
                SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
                format.setTimeZone(TimeZone.getTimeZone("UTC"));
                ParsePosition position = new ParsePosition(0);
                Date date = format.parse(value, position);
                if (date != null && position.getIndex() == value.length()) return date.getTime() / 1000L;
            } catch (Exception ignored) { }
        }
        return 0;
    }

    private static boolean finite(double v) { return !Double.isNaN(v) && !Double.isInfinite(v); }

    private static long seconds(String tf) {
        switch (tf) {
            case "M1": return 60; case "M5": return 300; case "M15": return 900;
            case "M30": return 1800; case "H1": return 3600; case "H4": return 14400;
            case "D1": return 86400; default: return 60;
        }
    }

    private static final class Store extends SQLiteOpenHelper {
        private final Map<String,List<Candle>> cache = new HashMap<>();
        Store(Context context) { super(context, "xaus_spot_samples.db", null, 1); }
        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE samples (ts INTEGER PRIMARY KEY, price REAL NOT NULL)");
            db.execSQL("CREATE INDEX samples_ts ON samples(ts)");
        }
        @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) { }

        synchronized void add(long ts, double price) {
            cache.clear();
            SQLiteDatabase db = getWritableDatabase();
            android.content.ContentValues values = new android.content.ContentValues();
            values.put("ts", ts); values.put("price", price);
            db.insertWithOnConflict("samples", null, values, SQLiteDatabase.CONFLICT_REPLACE);
            db.delete("samples", "ts < ?", new String[]{String.valueOf(ts - 40L * 86400L)});
        }
        synchronized void addBatch(List<long[]> times,List<Double> prices) {
            cache.clear();
            SQLiteDatabase db=getWritableDatabase();
            db.beginTransaction();
            try {
                for(int i=0;i<times.size();i++) {
                    android.content.ContentValues values=new android.content.ContentValues();
                    values.put("ts",times.get(i)[0]); values.put("price",prices.get(i));
                    db.insertWithOnConflict("samples",null,values,SQLiteDatabase.CONFLICT_REPLACE);
                }
                long newest=times.get(times.size()-1)[0];
                db.delete("samples","ts < ?",new String[]{String.valueOf(newest-40L*86400L)});
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
        }


        synchronized List<Candle> aggregate(String tf) {
            List<Candle> cached=cache.get(tf);
            if(cached!=null) return cached;
            long step = seconds(tf);
            SQLiteDatabase db = getReadableDatabase();
            Cursor cursor = db.rawQuery("SELECT ts, price FROM samples ORDER BY ts ASC", null);
            List<Candle> output = new ArrayList<>();
            long bucket = -1, previousTs = 0;
            double open = 0, high = 0, low = 0, close = 0;
            int count = 0;
            try {
                while (cursor.moveToNext()) {
                    long ts = cursor.getLong(0);
                    double price = cursor.getDouble(1);
                    long currentBucket = (ts / step) * step;
                    if (currentBucket != bucket) {
                        if (count > 0) output.add(new Candle(bucket, open, high, low, close, count));
                        bucket = currentBucket; open = high = low = close = price; count = 1;
                    } else {
                        high = Math.max(high, price); low = Math.min(low, price);
                        close = price; count++;
                    }
                    previousTs = ts;
                }
                if (count > 0) output.add(new Candle(bucket, open, high, low, close, count));
            } finally { cursor.close(); }
            cache.put(tf,output);
            return output;
        }
    }
}
