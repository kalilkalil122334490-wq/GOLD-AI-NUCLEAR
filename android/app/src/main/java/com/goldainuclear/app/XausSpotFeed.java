package com.goldainuclear.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Free Biquote XAUUSD feed. Uses one provider for both the displayed quote and
 * OHLC candles, avoiding the price mismatch caused by combining unrelated feeds.
 * Biquote's published API is public/no-key; it is an indicative MT5-derived feed,
 * not a JustMarkets account connection or executable broker quote.
 */
final class XausSpotFeed {
    static final long POLL_MS = 30_000L;
    private static final String BASE = "https://biquote.io/api";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static final class Candle {
        final long timestamp;
        final double open, high, low, close;
        final int samples;
        final boolean fullOhlc;
        Candle(long timestamp, double open, double high, double low, double close, int samples) {
            this(timestamp, open, high, low, close, samples, false);
        }
        Candle(long timestamp, double open, double high, double low, double close, int samples, boolean fullOhlc) {
            this.timestamp=timestamp; this.open=open; this.high=high; this.low=low;
            this.close=close; this.samples=samples; this.fullOhlc=fullOhlc;
        }
    }

    static final class Snapshot {
        final double price;
        final long timestamp;
        final String source;
        final List<Candle> candles;
        final double bid, ask, spread;
        final String candleStatus;
        Snapshot(double price, long timestamp, double bid, double ask, double spread, List<Candle> candles, String candleStatus) {
            this.price=price; this.timestamp=timestamp; this.bid=bid; this.ask=ask; this.spread=spread;
            this.source="Biquote • XAUUSD • MT5-derived indicative feed";
            this.candles=candles; this.candleStatus=candleStatus;
        }
    }

    interface Callback { void onUpdate(Snapshot snapshot, String error); }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String,List<Candle>> bars = new HashMap<>();
    private Callback callback;
    private String timeframe="M15";
    private boolean running=false, inFlight=false, refreshRequested=false;
    private double latestPrice=Double.NaN, latestBid=Double.NaN, latestAsk=Double.NaN, latestSpread=Double.NaN;
    private long latestTimestamp=0;

    XausSpotFeed(Context context) { }

    synchronized void start(String selectedTimeframe, Callback listener) {
        timeframe=selectedTimeframe; callback=listener;
        if(running) return;
        running=true; poll();
    }

    void setTimeframe(String selectedTimeframe) {
        synchronized(this) { timeframe=selectedTimeframe; refreshRequested=true; }
        handler.post(() -> {
            synchronized(this) { if(!running || inFlight) return; }
            handler.removeCallbacks(pollTask);
            poll();
        });
    }

    synchronized List<Candle> getCandles(String selectedTimeframe) {
        List<Candle> found=bars.get(selectedTimeframe);
        return found==null ? Collections.emptyList() : new ArrayList<>(found);
    }

    void stop() {
        running=false; handler.removeCallbacks(pollTask);
    }

    private final Runnable pollTask=this::poll;

    private void poll() {
        if(!running || inFlight) return;
        inFlight=true;
        IO.execute(() -> {
            Snapshot snapshot=null; String error=null;
            try {
                JSONObject quote=getJson(BASE+"/XAUUSD?allowStale=false");
                String state=quote.optString("marketState","unknown");
                if(!"open".equalsIgnoreCase(state)) throw new IllegalStateException("سوق الذهب مغلق أو لا توجد تسعيرة حية");
                if(quote.optBoolean("stale",true)) throw new IllegalStateException("تسعيرة XAUUSD قديمة");
                double age=quote.optDouble("quoteAgeSeconds",999999);
                if(age>120) throw new IllegalStateException("آخر سعر أقدم من 120 ثانية");
                double mid=quote.optDouble("mid",Double.NaN);
                double bid=quote.optDouble("bid",Double.NaN), ask=quote.optDouble("ask",Double.NaN);
                if(!finite(mid)||mid<=0||!finite(bid)||!finite(ask)||bid<=0||ask<bid)
                    throw new IllegalStateException("بيانات سعر XAUUSD غير صالحة");
                long ts=parseIso(quote.optString("timestamp",""));
                long now=System.currentTimeMillis()/1000L;
                if(ts<=0||ts>now||now-ts>120) throw new IllegalStateException("توقيت سعر XAUUSD غير حديث");
                double spread=ask-bid;

                String selected;
                synchronized(this) {
                    latestPrice=mid; latestBid=bid; latestAsk=ask; latestSpread=spread; latestTimestamp=ts;
                    selected=timeframe;
                }
                // Signal frames are always refreshed; the selected chart frame is added as needed.
                String[] frames = selected.equals("M1")||selected.equals("M5")||selected.equals("M15")
                    ? new String[]{"M1","M5","M15"} : new String[]{"M1","M5","M15",selected};
                StringBuilder candleErrors=new StringBuilder();
                for(String frame:frames) {
                    try {
                        // Consistent history depth: up to 400 real OHLC candles for every timeframe.
                        int limit=400;
                        List<Candle> loaded=fetchBars(frame,limit);
                        if(!loaded.isEmpty()) synchronized(this) { bars.put(frame,loaded); }
                    } catch(Exception ex) {
                        if(candleErrors.length()>0) candleErrors.append(" • ");
                        candleErrors.append(frame).append(": ").append(ex.getMessage()==null?"فشل التحميل":ex.getMessage());
                    }
                }
                List<Candle> selectedBars;
                synchronized(this) { selectedBars=new ArrayList<>(bars.containsKey(selected)?bars.get(selected):Collections.emptyList()); }
                snapshot=new Snapshot(mid,ts,bid,ask,spread,selectedBars,
                    candleErrors.length()==0 ? "تم تحديث الشموع المطلوبة بنجاح" : "تعذر تحديث بعض الأطر: "+candleErrors);
            } catch(Exception ex) {
                error=ex.getMessage()==null?"تعذر الاتصال بمصدر Biquote":ex.getMessage();
            }
            final Snapshot result=snapshot; final String failure=error;
            MAIN.post(() -> {
                boolean refreshNow;
                synchronized(XausSpotFeed.this) {
                    inFlight=false;
                    refreshNow=refreshRequested;
                    refreshRequested=false;
                }
                if(callback!=null && running) callback.onUpdate(result,failure);
                if(running) handler.postDelayed(pollTask,refreshNow?0L:(result!=null?POLL_MS:60_000L));
            });
        });
    }

    private List<Candle> fetchBars(String frame,int limit) throws Exception {
        String interval;
        switch(frame) {
            case "M1": interval="1m"; break; case "M5": interval="5m"; break;
            case "M15": interval="15m"; break; case "M30": interval="30m"; break;
            case "H1": interval="1h"; break; case "H4": interval="4h"; break;
            case "D1": interval="1d"; break; default: interval="15m";
        }
        JSONObject json=getJson(BASE+"/XAUUSD/ohlc?interval="+interval+"&limit="+limit);
        JSONArray array=json.optJSONArray("bars");
        if(array==null) throw new IllegalStateException("استجابة شموع "+frame+" غير صالحة");
        List<Candle> out=new ArrayList<>();
        for(int i=0;i<array.length();i++) {
            JSONObject b=array.optJSONObject(i); if(b==null) continue;
            long ts=parseIso(b.optString("openTime",""));
            double o=b.optDouble("open",Double.NaN), h=b.optDouble("high",Double.NaN);
            double l=b.optDouble("low",Double.NaN), c=b.optDouble("close",Double.NaN);
            if(ts<=0||!validOhlc(o,h,l,c)) continue;
            // Keep the current forming candle for the chart; signal engine excludes the newest bar.
            out.add(new Candle(ts,o,h,l,c,0,true));
        }
        Collections.sort(out,(a,b)->Long.compare(a.timestamp,b.timestamp));
        return out;
    }

    private static JSONObject getJson(String address) throws Exception {
        HttpURLConnection connection=(HttpURLConnection)new URL(address).openConnection();
        connection.setRequestMethod("GET"); connection.setConnectTimeout(8000); connection.setReadTimeout(8000);
        connection.setRequestProperty("Accept","application/json");
        connection.setRequestProperty("User-Agent","GOLD-AI-NUCLEAR-Android/1.1");
        try {
            int status=connection.getResponseCode();
            if(status!=200) throw new IllegalStateException("مصدر Biquote أعاد HTTP "+status);
            StringBuilder body=new StringBuilder();
            try(InputStream input=connection.getInputStream();
                BufferedReader reader=new BufferedReader(new InputStreamReader(input,"UTF-8"))) {
                String line; while((line=reader.readLine())!=null) body.append(line);
            }
            return new JSONObject(body.toString());
        } finally { connection.disconnect(); }
    }

    private static long parseIso(String value) {
        if(value==null||value.trim().isEmpty()) return 0;
        String[] patterns={"yyyy-MM-dd'T'HH:mm:ss.SSSXXX","yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSX","yyyy-MM-dd'T'HH:mm:ssX"};
        for(String pattern:patterns) try {
            SimpleDateFormat f=new SimpleDateFormat(pattern,Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            ParsePosition p=new ParsePosition(0); Date d=f.parse(value,p);
            if(d!=null&&p.getIndex()==value.length()) return d.getTime()/1000L;
        } catch(Exception ignored) { }
        return 0;
    }
    private static boolean validOhlc(double o,double h,double l,double c) {
        return finite(o)&&finite(h)&&finite(l)&&finite(c)&&l>0&&h>=l&&o>=l&&o<=h&&c>=l&&c<=h;
    }
    private static boolean finite(double v) { return !Double.isNaN(v)&&!Double.isInfinite(v); }
}
