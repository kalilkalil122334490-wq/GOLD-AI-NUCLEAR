package com.goldainuclear.app;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity {
    private TextView livePrice, feedStatus;
    private CandlestickChartView candleChart;
    private String selectedTimeframe = "M1";
    private boolean requestInFlight = false;
    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private final Runnable refreshTask = new Runnable() {
        @Override public void run() {
            refreshMarketData();
            refreshHandler.postDelayed(this, 30000L);
        }
    };

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView text(String value, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(0xFF17212B);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setPadding(dp(12), dp(9), dp(12), dp(9));
        return view;
    }

    private void section(LinearLayout root, String heading, String detail) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(0xFFF1F5F8);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(6), 0, dp(6));
        card.setLayoutParams(params);
        card.addView(text(heading, 16, true));
        card.addView(text(detail, 13, false));
        root.addView(card);
    }

    private void chooseTimeframe(LinearLayout root, String tf) {
        Button button = new Button(this);
        button.setText(tf);
        button.setAllCaps(false);
        button.setTextSize(12);
        button.setMinHeight(dp(42));
        button.setOnClickListener(v -> {
            selectedTimeframe = tf;
            refreshMarketData();
        });
        root.addView(button, new LinearLayout.LayoutParams(0, dp(46), 1f));
    }

    private void refreshMarketData() {
        if (requestInFlight || feedStatus == null) return;
        requestInFlight = true;
        feedStatus.setText("FETCHING VERIFIED " + selectedTimeframe + " DATA…");
        YahooGoldFeed.fetch(selectedTimeframe, (snapshot, error) -> {
            requestInFlight = false;
            if (isFinishing() || isDestroyed()) return;
            if (error != null || snapshot == null) {
                feedStatus.setText("FEED UNAVAILABLE • " + (error == null ? "No data" : error));
                livePrice.setText("XAUUSD  —");
                candleChart.setCandles(null);
                return;
            }
            livePrice.setText(String.format(java.util.Locale.US, "XAUUSD  %.2f", snapshot.lastPrice));
            candleChart.setCandles(snapshot.candles);
            long age = Math.max(0L, System.currentTimeMillis() / 1000L - snapshot.quoteTimestamp);
            feedStatus.setText(snapshot.source + " • " + snapshot.timeframe + " • "
                + snapshot.candles.size() + " validated candles • quote age " + age + "s");
        });
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xFF101C2B);
        getWindow().setNavigationBarColor(0xFF101C2B);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(10), dp(8), dp(10), dp(18));
        root.setBackgroundColor(0xFFFFFFFF);

        TextView title = text("GOLD AI NUCLEAR", 23, true);
        title.setTextColor(0xFF10243A);
        root.addView(title);
        root.addView(text("XAUUSD • unified indicative feed", 13, false));
        livePrice = text("XAUUSD  —", 27, true);
        livePrice.setTextColor(0xFF087443);
        root.addView(livePrice);
        feedStatus = text("Waiting for verified market feed…", 11, false);
        root.addView(feedStatus);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        chooseTimeframe(row1, "M1"); chooseTimeframe(row1, "M5");
        chooseTimeframe(row1, "M15"); chooseTimeframe(row1, "M30");
        root.addView(row1);
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        chooseTimeframe(row2, "H1"); chooseTimeframe(row2, "H4");
        chooseTimeframe(row2, "D1");
        root.addView(row2);

        section(root, "LIVE XAUUSD CANDLES", "Price and candles below are taken from the same Yahoo Finance XAUUSD=X snapshot. Indicative data; it may differ from JustMarkets.");
        candleChart = new CandlestickChartView(this);
        root.addView(candleChart, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(285)));

        section(root, "SIGNAL • WAIT", "No BUY or SELL until multi-timeframe OHLC validation and the analysis engine are connected. This avoids unsupported trade calls.");
        section(root, "PENDING / LIVE TRADES", "Pending BUY LIMIT / SELL LIMIT / BUY STOP / SELL STOP and live trade recommendations remain disabled until verified entry, stop-loss and target calculations are implemented.");
        section(root, "DATA STATUS", "No fabricated candles. If the provider is unavailable or data is stale, the price and chart are cleared and no signal is issued.");

        scroll.addView(root);
        setContentView(scroll);
        refreshMarketData();
        refreshHandler.postDelayed(refreshTask, 30000L);
    }

    @Override public void onDestroy() {
        refreshHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
