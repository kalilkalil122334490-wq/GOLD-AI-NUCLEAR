package com.goldainuclear.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonArray;
import com.microsoft.signalr.HubConnection;
import com.microsoft.signalr.HubConnectionBuilder;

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
import java.util.concurrent.Future;

/**
 * Free Biquote XAUUSD feed. Uses one provider for both the displayed quote and
 * OHLC candles, avoiding the price mismatch caused by combining unrelated feeds.
 * Biquote's published API is public/no-key; it is an indicative MT5-derived feed,
 * not an XM/MT5 account connection or executable broker quote.
 */
final class XausSpotFeed {
    static final long POLL_MS = 30_000L;
    private static final String BASE = "https://biquote.io/api";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final ExecutorService BAR_IO = Executors.newFixedThreadPool(4);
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
        final boolean quoteFresh;
        final String quoteError;
        Snapshot(double price, long timestamp, double bid, double ask, double spread,
                 List<Candle> candles, String candleStatus, boolean quoteFresh, String quoteError) {
            this.price=price; this.timestamp=timestamp; this.bid=bid; this.ask=ask; this.spread=spread;
            this.source="Biquote • XAUUSD • MT5-derived indicative feed";
            this.candles=candles; this.candleStatus=candleStatus;
            this.quoteFresh=quoteFresh; this.quoteError=quoteError;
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
    private HubConnection liveConnection;
    private boolean liveConnecting=false;
    private int reconnectAttempt=0;
    private long lastLiveUiPublishAt=0L;
    private volatile boolean hasLoggedLiveTick=false;
    private final Runnable reconnectTask=() -> connectLiveStream();

    XausSpotFeed(Context context) { }

    synchronized void start(String selectedTimeframe, Callback listener) {
        timeframe=selectedTimeframe; callback=listener;
        if(running) return;
        running=true; connectLiveStream(); poll();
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

    void refreshNow() {
        synchronized(this) {
            if(!running) return;
            refreshRequested=true;
            if(inFlight) return;
        }
        handler.post(() -> {
            synchronized(XausSpotFeed.this) { if(!running || inFlight) return; }
            handler.removeCallbacks(pollTask);
            poll();
        });
    }

    void stop() {
        running=false;
        handler.removeCallbacks(pollTask);
        handler.removeCallbacks(reconnectTask);
        HubConnection old;
        synchronized(this) { old=liveConnection; liveConnection=null; liveConnecting=false; }
        if(old!=null) old.stop();
    }

    private void connectLiveStream() {
        synchronized(this) {
            if(!running || liveConnecting || liveConnection!=null) return;
            liveConnecting=true;
        }
        final HubConnection connection;
        try {
            connection=HubConnectionBuilder.create("https://biquote.io/hubs/tick").build();
            connection.on("ReceiveTick", (JsonElement payload) -> handleLiveTick(payload), JsonElement.class);
            connection.onClosed(error -> {
                synchronized(XausSpotFeed.this) {
                    if(liveConnection==connection) liveConnection=null;
                    liveConnecting=false;
                }
                Log.w("GoldLiveFeed","SignalR connection closed",error);
                scheduleReconnect();
            });
            synchronized(this) { liveConnection=connection; }
            connection.start().subscribe(() -> {
                synchronized(XausSpotFeed.this) {
                    liveConnecting=false;
                }
                Log.i("GoldLiveFeed","SignalR transport connected; sending XAUUSD subscription");
                connection.invoke(Void.class, "Subscribe", new Object[]{new String[]{"XAUUSD"}})
                    .subscribe(ignored -> {
                        synchronized(XausSpotFeed.this) {
                            reconnectAttempt=0;
                        }
                        Log.i("GoldLiveFeed","SignalR connected; XAUUSD subscription accepted");
                    }, error -> {
                        synchronized(XausSpotFeed.this) {
                            if(liveConnection==connection) liveConnection=null;
                            liveConnecting=false;
                        }
                        Log.w("GoldLiveFeed","XAUUSD subscription failed; releasing connection for retry",error);
                        try { connection.stop(); } catch(Exception stopError) {
                            Log.w("GoldLiveFeed","SignalR stop after subscription failure",stopError);
                        }
                        scheduleReconnect();
                    });
            }, error -> {
                synchronized(XausSpotFeed.this) {
                    if(liveConnection==connection) liveConnection=null;
                    liveConnecting=false;
                }
                Log.w("GoldLiveFeed","SignalR start failed",error);
                try { connection.stop(); } catch(Exception stopError) {
                    Log.w("GoldLiveFeed","SignalR stop after start failure",stopError);
                }
                scheduleReconnect();
            });
        } catch(Exception error) {
            synchronized(this) { liveConnecting=false; liveConnection=null; }
            Log.w("GoldLiveFeed","SignalR setup failed",error);
            scheduleReconnect();
        }
    }

    private void scheduleReconnect() {
        long delay;
        synchronized(this) {
            if(!running) return;
            reconnectAttempt=Math.min(reconnectAttempt+1,6);
            delay=Math.min(60000L, 2000L << (reconnectAttempt-1));
        }
        handler.removeCallbacks(reconnectTask);
        handler.postDelayed(reconnectTask,delay);
    }

    private void handleLiveTick(JsonElement payload) {
        try {
            JsonElement item=payload;
            if(item!=null && item.isJsonArray()) {
                JsonArray array=item.getAsJsonArray();
                if(array.size()==0) return;
                item=array.get(0);
            }
            if(item==null || !item.isJsonObject()) return;
            JsonObject tick=item.getAsJsonObject();
            if(tick.has("symbol") && !"XAUUSD".equalsIgnoreCase(tick.get("symbol").getAsString())) return;
            double bid=jsonNumber(tick,"bid"), ask=jsonNumber(tick,"ask");
            double mid=jsonNumber(tick,"mid");
            if(!finite(mid) && finite(bid) && finite(ask)) mid=(bid+ask)/2.0;
            if(!finite(mid)||mid<=0||!finite(bid)||!finite(ask)||bid<=0||ask<bid) return;
            long ts=parseIso(tick.has("timestamp")?tick.get("timestamp").getAsString():"");
            long now=System.currentTimeMillis()/1000L;
            if(ts<=0||ts>now||now-ts>120) return;
            synchronized(this) {
                if(ts<latestTimestamp) return;
                latestPrice=mid; latestBid=bid; latestAsk=ask; latestSpread=ask-bid; latestTimestamp=ts;
                applyLiveQuoteToCachedBars(mid,ts);
            }
            if (!hasLoggedLiveTick) {
                hasLoggedLiveTick=true;
                Log.i("GoldLiveFeed","First validated XAUUSD tick received");
            }
            Log.i("GoldLiveFeed","Validated XAUUSD SignalR tick timestamp="+ts+" mid="+mid);
            long wall=System.currentTimeMillis();
            if(wall-lastLiveUiPublishAt<1000L) return;
            lastLiveUiPublishAt=wall;
            String selected;
            List<Candle> selectedBars;
            synchronized(this) {
                selected=timeframe;
                selectedBars=new ArrayList<>(bars.containsKey(selected)?bars.get(selected):Collections.emptyList());
            }
            Snapshot snapshot=new Snapshot(mid,ts,bid,ask,ask-bid,selectedBars,
                "بث مباشر عبر SignalR • شموع "+selected, true, null);
            MAIN.post(() -> {
                if(callback!=null && running) callback.onUpdate(snapshot,null);
            });
        } catch(Exception error) {
            Log.w("GoldLiveFeed","Rejected SignalR tick payload",error);
        }
    }

    private static double jsonNumber(JsonObject obj,String key) {
        try { return obj.has(key)&&!obj.get(key).isJsonNull()?obj.get(key).getAsDouble():Double.NaN; }
        catch(Exception e) { return Double.NaN; }
    }

    private void applyLiveQuoteToCachedBars(double mid,long ts) {
        String[] names={"M1","M5","M15","M30","H1","H4","D1"};
        long[] periods={60L,300L,900L,1800L,3600L,14400L,86400L};
        for(int i=0;i<names.length;i++) {
            List<Candle> existing=bars.get(names[i]);
            if(existing==null) continue;
            long bucket=(ts/periods[i])*periods[i];
            ArrayList<Candle> merged=new ArrayList<>(existing);
            if(!merged.isEmpty()&&merged.get(merged.size()-1).timestamp==bucket) {
                Candle last=merged.get(merged.size()-1);
                merged.set(merged.size()-1,new Candle(bucket,last.open,Math.max(last.high,mid),
                    Math.min(last.low,mid),mid,last.samples+1,last.fullOhlc));
            } else if(merged.isEmpty()||merged.get(merged.size()-1).timestamp<bucket) {
                merged.add(new Candle(bucket,mid,mid,mid,mid,1,false));
            }
            if(merged.size()>1000) merged=new ArrayList<>(merged.subList(merged.size()-1000,merged.size()));
            bars.put(names[i],merged);
        }
    }

    private final Runnable pollTask=this::poll;

    private void poll() {
        if(!running || inFlight) return;
        inFlight=true;
        IO.execute(() -> {
            double mid=Double.NaN, bid=Double.NaN, ask=Double.NaN, spread=Double.NaN;
            long ts=0L;
            String quoteError=null;
            StringBuilder candleErrors=new StringBuilder();

            // Quote and candles are independent requests. A quote outage must not
            // prevent OHLC history from loading and the chart from remaining useful.
            try {
                JSONObject quote=getJson(BASE+"/XAUUSD?allowStale=false");
                String state=quote.optString("marketState","unknown");
                if(!"open".equalsIgnoreCase(state))
                    throw new IllegalStateException("سوق الذهب مغلق أو لا توجد تسعيرة حية");
                if(quote.optBoolean("stale",true))
                    throw new IllegalStateException("تسعيرة XAUUSD قديمة");
                double age=quote.optDouble("quoteAgeSeconds",999999);
                if(age>120) throw new IllegalStateException("آخر سعر أقدم من 120 ثانية");
                mid=quote.optDouble("mid",Double.NaN);
                bid=quote.optDouble("bid",Double.NaN);
                ask=quote.optDouble("ask",Double.NaN);
                if(!finite(mid)||mid<=0||!finite(bid)||!finite(ask)||bid<=0||ask<bid)
                    throw new IllegalStateException("بيانات سعر XAUUSD غير صالحة");
                ts=parseIso(quote.optString("timestamp",""));
                long now=System.currentTimeMillis()/1000L;
                if(ts<=0||ts>now||now-ts>120)
                    throw new IllegalStateException("توقيت سعر XAUUSD غير حديث");
                spread=ask-bid;
                Log.i("GoldLiveFeed","REST quote validated; XAUUSD timestamp="+ts+" mid="+mid);
                synchronized(this) {
                    if (ts > latestTimestamp) {
                        latestPrice=mid; latestBid=bid; latestAsk=ask;
                        latestSpread=spread; latestTimestamp=ts;
                    } else if (latestTimestamp > 0) {
                        // Never let a slower REST response overwrite a newer streamed tick.
                        mid=latestPrice; bid=latestBid; ask=latestAsk;
                        spread=latestSpread; ts=latestTimestamp;
                    }
                }
            } catch(Exception ex) {
                quoteError=ex.getMessage()==null?"تعذر الاتصال بمصدر Biquote":ex.getMessage();
                Log.w("GoldLiveFeed","REST quote validation failed: "+quoteError,ex);
            }

            String selected;
            synchronized(this) { selected=timeframe; }
            String[] frames = new String[]{"M1","M5","M15","M30","H1","H4","D1"};
            // Fetch all seven frames concurrently. This keeps the chart timeframe cache warm
            // and lets the multi-timeframe council compare short and long horizons.
            Map<String,Future<List<Candle>>> pending=new HashMap<>();
            for(String frame:frames) pending.put(frame,BAR_IO.submit(() -> fetchBars(frame,1000)));
            for(String frame:frames) {
                try {
                    List<Candle> loaded=pending.get(frame).get();
                    if(!loaded.isEmpty()) synchronized(this) {
                        ArrayList<Candle> refreshed = new ArrayList<>(loaded);
                        List<Candle> previous = bars.get(frame);
                        long period = frameSeconds(frame);
                        long liveBucket = ts > 0 ? (ts / period) * period : -1L;
                        if (previous != null && !previous.isEmpty() && liveBucket > 0) {
                            Candle sampled = previous.get(previous.size()-1);
                            if (!sampled.fullOhlc && sampled.timestamp == liveBucket
                                    && (refreshed.isEmpty()
                                        || refreshed.get(refreshed.size()-1).timestamp < liveBucket)) {
                                refreshed.add(sampled);
                            }
                        }
                        bars.put(frame,refreshed);
                    }
                    else {
                        if(candleErrors.length()>0) candleErrors.append(" • ");
                        candleErrors.append(frame).append(": لا توجد شموع في الاستجابة");
                    }
                } catch(Exception ex) {
                    if(candleErrors.length()>0) candleErrors.append(" • ");
                    Throwable cause=ex.getCause()==null?ex:ex.getCause();
                    candleErrors.append(frame).append(": ")
                        .append(cause.getMessage()==null?"فشل التحميل":cause.getMessage());
                }
            }

            if (quoteError == null && finite(mid) && ts > 0) {
                synchronized (this) { applyLiveQuoteToCachedBars(mid,ts); }
            }

            if (quoteError != null) {
                synchronized (this) {
                    long nowSeconds = System.currentTimeMillis() / 1000L;
                    if (latestTimestamp > 0 && nowSeconds - latestTimestamp <= 120L) {
                        mid=latestPrice; bid=latestBid; ask=latestAsk; spread=latestSpread;
                        ts=latestTimestamp; quoteError=null;
                    }
                }
            }

            List<Candle> selectedBars;
            synchronized(this) {
                selectedBars=new ArrayList<>(bars.containsKey(selected)?bars.get(selected):Collections.emptyList());
            }
            String candleStatus=candleErrors.length()==0
                ? "تم تحديث الشموع المطلوبة بنجاح"
                : "تعذر تحديث بعض الأطر: "+candleErrors;
            if(quoteError!=null) candleStatus += " • السعر: "+quoteError;
            Snapshot snapshot=new Snapshot(mid,ts,bid,ask,spread,selectedBars,candleStatus,
                quoteError==null,quoteError);
            final String quoteFailure=quoteError;
            final Snapshot deliveredSnapshot=snapshot;

            MAIN.post(() -> {
                boolean refreshNow;
                synchronized(XausSpotFeed.this) {
                    inFlight=false;
                    refreshNow=refreshRequested;
                    refreshRequested=false;
                }
                if(callback!=null && running) callback.onUpdate(deliveredSnapshot,quoteFailure);
                if(running) handler.postDelayed(pollTask,refreshNow?0L:POLL_MS);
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
    private static long frameSeconds(String frame) {
        switch(frame) {
            case "M1": return 60L; case "M5": return 300L; case "M15": return 900L;
            case "M30": return 1800L; case "H1": return 3600L;
            case "H4": return 14400L; case "D1": return 86400L;
            default: return 900L;
        }
    }
    private static boolean validOhlc(double o,double h,double l,double c) {
        return finite(o)&&finite(h)&&finite(l)&&finite(c)&&l>0&&h>=l&&o>=l&&o<=h&&c>=l&&c<=h;
    }
    private static boolean finite(double v) { return !Double.isNaN(v)&&!Double.isInfinite(v); }
}
