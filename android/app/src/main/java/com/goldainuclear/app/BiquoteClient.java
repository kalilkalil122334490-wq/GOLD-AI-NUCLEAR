package com.goldainuclear.app;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

final class BiquoteClient {
    static final String BASE = "https://biquote.io";
    static final String[] FRAMES = {"M1", "M5", "M15", "M30", "H1", "H4", "D1"};

    static final class Quote {
        final double bid, ask;
        final long timestamp;
        final String source;
        Quote(double bid, double ask, long timestamp, String source) {
            this.bid = bid; this.ask = ask; this.timestamp = timestamp; this.source = source;
        }
        double mid() { return (bid + ask) / 2.0; }
    }

    static final class Bar {
        final long time;
        final double open, high, low, close;
        Bar(long time, double open, double high, double low, double close) {
            this.time = time; this.open = open; this.high = high; this.low = low; this.close = close;
        }
    }

    private static JSONObject get(String path) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("Accept", "application/json");
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
            BufferedReader reader = new BufferedReader(new InputStreamReader(c.getInputStream()));
            StringBuilder body = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) body.append(line);
            reader.close();
            return new JSONObject(body.toString());
        } finally {
            c.disconnect();
        }
    }

    private static long timestamp(Object value) throws Exception {
        if (value instanceof Number) {
            long n = ((Number) value).longValue();
            return n > 10000000000L ? n / 1000L : n;
        }
        return Instant.parse(String.valueOf(value)).getEpochSecond();
    }

    static Quote quote() throws Exception {
        JSONObject j = get("/api/XAUUSD?allowStale=false");
        double bid = j.getDouble("bid");
        double ask = j.getDouble("ask");
        long time = timestamp(j.get("timestamp"));
        String source = j.optString("source", "Unknown MT5 feed");
        long now = System.currentTimeMillis() / 1000L;
        if (bid <= 0 || ask < bid || source.trim().isEmpty()) throw new Exception("Invalid quote payload");
        if (time > now + 60L) throw new Exception("Quote timestamp is in the future");
        if (now - time > 300L) throw new Exception("Quote is stale");
        return new Quote(bid, ask, time, source);
    }

    static List<Bar> candles(String frame) throws Exception {
        String interval;
        switch (frame) {
            case "M1": interval = "1m"; break;
            case "M5": interval = "5m"; break;
            case "M15": interval = "15m"; break;
            case "M30": interval = "30m"; break;
            case "H1": interval = "1h"; break;
            case "H4": interval = "4h"; break;
            case "D1": interval = "1d"; break;
            default: throw new Exception("Unsupported timeframe");
        }
        JSONObject j = get("/api/XAUUSD/ohlc?interval=" + interval + "&limit=150");
        JSONArray bars = j.getJSONArray("bars");
        List<Bar> result = new ArrayList<>();
        long intervalSeconds;
        switch (frame) {
            case "M1": intervalSeconds = 60L; break;
            case "M5": intervalSeconds = 300L; break;
            case "M15": intervalSeconds = 900L; break;
            case "M30": intervalSeconds = 1800L; break;
            case "H1": intervalSeconds = 3600L; break;
            case "H4": intervalSeconds = 14400L; break;
            case "D1": intervalSeconds = 86400L; break;
            default: throw new Exception("Unsupported timeframe");
        }
        // Providers may return newest-first. Normalize the sequence before validation.
        for (int i = 0; i < bars.length(); i++) {
            JSONObject b = bars.getJSONObject(i);
            Object time = b.has("openTime") ? b.get("openTime") : b.get("timestamp");
            long ts = timestamp(time);
            double open = b.getDouble("open"), high = b.getDouble("high");
            double low = b.getDouble("low"), close = b.getDouble("close");
            result.add(new Bar(ts, open, high, low, close));
        }
        result.sort((a, b) -> Long.compare(a.time, b.time));

        long previous = -1L;
        for (int i = 0; i < result.size(); i++) {
            Bar bar = result.get(i);
            String problem = null;
            if (bar.time <= 0) problem = "timestamp is missing";
            else if (bar.time > System.currentTimeMillis() / 1000L + 60L)
                problem = "timestamp is in the future";
            else if (bar.time % intervalSeconds != 0L)
                problem = "timestamp is not aligned to " + frame;
            else if (bar.time == previous) problem = "duplicate timestamp";
            else if (bar.time < previous) problem = "timestamps are out of order";
            else if (!Double.isFinite(bar.open) || !Double.isFinite(bar.high) ||
                    !Double.isFinite(bar.low) || !Double.isFinite(bar.close))
                problem = "non-finite OHLC value";
            else if (bar.open <= 0 || bar.high <= 0 || bar.low <= 0 || bar.close <= 0)
                problem = "non-positive OHLC value";
            else if (bar.high < Math.max(bar.open, bar.close) ||
                    bar.low > Math.min(bar.open, bar.close) || bar.high < bar.low)
                problem = "inconsistent OHLC range";
            if (problem != null)
                throw new Exception("Invalid " + frame + " candle at sorted index " + i + ": " + problem);
            previous = bar.time;
        }
        if (result.size() < 60) throw new Exception("Insufficient candles: " + result.size() + " (need 60)");
        long now = System.currentTimeMillis() / 1000L;
        if (now - previous > intervalSeconds * 2L + 60L)
            throw new Exception("Latest " + frame + " candle is stale");
        return result;
    }
}
