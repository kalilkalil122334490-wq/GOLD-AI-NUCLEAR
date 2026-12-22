package com.goldainuclear.app;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Keyless indicative XAUUSD feed adapter.
 *
 * Yahoo Finance's chart endpoint is an unofficial/public endpoint and may
 * throttle or change. All returned values are labeled indicative and must
 * pass freshness/OHLC checks. It is not a JustMarkets quote.
 */
final class YahooGoldFeed {
    private static final String SYMBOL = "GC=F";
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static final class Candle {
        final long timestamp;
        final double open, high, low, close;
        Candle(long timestamp, double open, double high, double low, double close) {
            this.timestamp = timestamp;
            this.open = open; this.high = high; this.low = low; this.close = close;
        }
    }

    static final class Snapshot {
        final String timeframe;
        final String source;
        final double lastPrice;
        final long quoteTimestamp;
        final boolean quoteFresh;
        final List<Candle> candles;
        Snapshot(String timeframe, double lastPrice, long quoteTimestamp, boolean quoteFresh, List<Candle> candles) {
            this.timeframe = timeframe;
            this.lastPrice = lastPrice;
            this.quoteTimestamp = quoteTimestamp;
            this.quoteFresh = quoteFresh;
            this.candles = candles;
            this.source = "Yahoo Finance • GC=F COMEX gold futures proxy (indicative; not spot XAUUSD)";
        }
    }

    interface Callback {
        void onResult(Snapshot snapshot, String error);
    }

    static void fetch(String timeframe, Callback callback) {
        final String tf = timeframe == null ? "M1" : timeframe.toUpperCase(Locale.US);
        EXECUTOR.execute(() -> {
            Snapshot result = null;
            String error = null;
            try { result = request(tf); }
            catch (Exception ex) { error = ex.getMessage() == null ? "Feed unavailable" : ex.getMessage(); }
            final Snapshot delivered = result;
            final String failure = error;
            MAIN.post(() -> callback.onResult(delivered, failure));
        });
    }

    private static Snapshot request(String tf) throws Exception {
        String interval;
        String range;
        switch (tf) {
            case "M1": interval = "1m"; range = "1d"; break;
            case "M5": interval = "5m"; range = "5d"; break;
            case "M15": interval = "15m"; range = "1mo"; break;
            case "M30": interval = "30m"; range = "1mo"; break;
            case "H1": interval = "1h"; range = "3mo"; break;
            case "H4": interval = "1h"; range = "3mo"; break; // aggregated below
            case "D1": interval = "1d"; range = "1y"; break;
            default: throw new IllegalArgumentException("Unsupported timeframe");
        }
        URL url = new URL("https://query1.finance.yahoo.com/v8/finance/chart/" + SYMBOL
            + "?interval=" + interval + "&range=" + range + "&events=history");
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(12000);
        connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) GOLD-AI-NUCLEAR/0.1");
        connection.setRequestProperty("Accept", "application/json");
        try {
            int status = connection.getResponseCode();
            if (status != 200) throw new IllegalStateException("Market feed HTTP " + status);
            StringBuilder body = new StringBuilder();
            try (InputStream input = connection.getInputStream();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) body.append(line);
            }
            JSONObject root = new JSONObject(body.toString());
            JSONObject chart = root.getJSONObject("chart");
            if (chart.has("error") && !chart.isNull("error"))
                throw new IllegalStateException("Market provider returned an error");
            JSONObject result = chart.getJSONArray("result").getJSONObject(0);
            JSONObject meta = result.getJSONObject("meta");
            JSONArray timestamps = result.optJSONArray("timestamp");
            JSONObject quote = result.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0);
            if (timestamps == null) throw new IllegalStateException("No candle timestamps returned");
            JSONArray opens = quote.optJSONArray("open");
            JSONArray highs = quote.optJSONArray("high");
            JSONArray lows = quote.optJSONArray("low");
            JSONArray closes = quote.optJSONArray("close");
            if (opens == null || highs == null || lows == null || closes == null)
                throw new IllegalStateException("OHLC data is incomplete");
            List<Candle> candles = new ArrayList<>();
            long previous = 0;
            long now = System.currentTimeMillis() / 1000L;
            for (int i = 0; i < timestamps.length(); i++) {
                if (opens.isNull(i) || highs.isNull(i) || lows.isNull(i) || closes.isNull(i)) continue;
                long ts = timestamps.getLong(i);
                double o = opens.getDouble(i), h = highs.getDouble(i), l = lows.getDouble(i), c = closes.getDouble(i);
                if (ts <= previous || ts > now || !finite(o) || !finite(h) || !finite(l) || !finite(c)
                    || l <= 0 || l > Math.min(o, c) || h < Math.max(o, c)) continue;
                previous = ts;
                candles.add(new Candle(ts, o, h, l, c));
            }
            if ("H4".equals(tf)) candles = aggregateFourHour(candles);
            if (candles.isEmpty()) throw new IllegalStateException("Provider returned no valid candles");
            long newestCandle = candles.get(candles.size() - 1).timestamp;
            long maxAge = "D1".equals(tf) ? 172800L : 2L * timeframeSeconds(tf);
            if (now - newestCandle > maxAge) throw new IllegalStateException("Latest OHLC candle is stale");

            // Keep valid candles visible when Yahoo's separate quote metadata is delayed.
            // Never label a stale quote as live: fall back to the newest candle close and
            // carry an explicit freshness flag to the UI. Signals remain disabled.
            double providerPrice = meta.optDouble("regularMarketPrice", Double.NaN);
            long providerTime = meta.optLong("regularMarketTime", 0);
            boolean quoteFresh = finite(providerPrice) && providerPrice > 0
                && providerTime > 0 && providerTime <= now && now - providerTime <= 300;
            double displayPrice = quoteFresh ? providerPrice : candles.get(candles.size() - 1).close;
            long displayTime = quoteFresh ? providerTime : newestCandle;
            return new Snapshot(tf, displayPrice, displayTime, quoteFresh, candles);
        } finally {
            connection.disconnect();
        }
    }

    private static List<Candle> aggregateFourHour(List<Candle> hourly) {
        List<Candle> output = new ArrayList<>();
        for (int i = 0; i + 3 < hourly.size();) {
            long bucket = (hourly.get(i).timestamp / 14400L) * 14400L;
            if (hourly.get(i).timestamp != bucket
                || hourly.get(i + 1).timestamp != bucket + 3600L
                || hourly.get(i + 2).timestamp != bucket + 7200L
                || hourly.get(i + 3).timestamp != bucket + 10800L) { i++; continue; }
            Candle a = hourly.get(i), b = hourly.get(i + 1), c = hourly.get(i + 2), d = hourly.get(i + 3);
            output.add(new Candle(bucket, a.open, Math.max(Math.max(a.high,b.high),Math.max(c.high,d.high)),
                Math.min(Math.min(a.low,b.low),Math.min(c.low,d.low)), d.close));
            i += 4;
        }
        return output;
    }

    private static long timeframeSeconds(String tf) {
        switch (tf) {
            case "M1": return 60; case "M5": return 300; case "M15": return 900;
            case "M30": return 1800; case "H1": return 3600; case "H4": return 14400;
            default: return 86400;
        }
    }
    private static boolean finite(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }
    private YahooGoldFeed() {}
}
