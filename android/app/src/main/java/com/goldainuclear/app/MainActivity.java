package com.goldainuclear.app;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity {
    private WebView liveChart;
    private TextView livePrice;
    private TextView feedStatus;
    private String selectedTimeframe = "M1";
    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private final Runnable refreshTask = new Runnable() {
        @Override public void run() {
            refreshMarketData();
            refreshHandler.postDelayed(this, 60000L);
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
        view.setPadding(dp(16), dp(12), dp(16), dp(12));
        return view;
    }

    private void section(LinearLayout root, String heading, String detail) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(0xFFF1F5F8);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(8), 0, dp(8));
        card.setLayoutParams(params);
        card.addView(text(heading, 18, true));
        card.addView(text(detail, 14, false));
        root.addView(card);
    }

    private WebView createLiveChart() {
        liveChart = new WebView(this);
        liveChart.setBackgroundColor(0xFFFFFFFF);
        WebSettings settings = liveChart.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(false);
        liveChart.setWebChromeClient(new WebChromeClient());
        liveChart.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    view.loadData(
                        "<html><body style='font-family:sans-serif;padding:18px;color:#263445'>" +
                        "<h3>Chart unavailable</h3><p>Check your internet connection and reopen the app.</p>" +
                        "<p>No sample prices are displayed.</p></body></html>",
                        "text/html", "UTF-8");
                }
            }
        });
        liveChart.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(500)));

        String html = "<!doctype html><html><head><meta name='viewport' content='width=device-width, initial-scale=1'>" +
            "<style>html,body,#tv{margin:0;width:100%;height:100%;background:#fff;overflow:hidden}</style></head><body>" +
            "<div id='tv'></div><script type='text/javascript' src='https://s3.tradingview.com/tv.js'></script>" +
            "<script>new TradingView.widget({'autosize':true,'symbol':'OANDA:XAUUSD','interval':'1'," +
            "'timezone':'Europe/Istanbul','theme':'light','style':'1','locale':'en'," +
            "'enable_publishing':false,'allow_symbol_change':false,'hide_top_toolbar':false," +
            "'hide_legend':false,'save_image':false,'container_id':'tv'," +
            "'studies':['STD;EMA','STD;RSI']});</script></body></html>";
        liveChart.loadDataWithBaseURL("https://www.tradingview.com/", html, "text/html", "UTF-8", null);
        return liveChart;
    }

    private void refreshMarketData() {
        feedStatus.setText("Connecting to indicative XAUUSD feed…");
        YahooGoldFeed.fetch(selectedTimeframe, (snapshot, error) -> {
            if (isFinishing() || isDestroyed()) return;
            if (error != null || snapshot == null) {
                feedStatus.setText("FEED UNAVAILABLE • " + (error == null ? "No data" : error));
                return;
            }
            livePrice.setText(String.format(java.util.Locale.US, "XAUUSD  %.2f", snapshot.lastPrice));
            long age = Math.max(0L, System.currentTimeMillis() / 1000L - snapshot.quoteTimestamp);
            feedStatus.setText(snapshot.source + " • " + snapshot.timeframe + " • "
                + snapshot.candles.size() + " validated candles • quote age " + age + "s");
        });
    }

    private void chooseTimeframe(LinearLayout root, String tf) {
        Button button = new Button(this);
        button.setText(tf);
        button.setAllCaps(false);
        button.setOnClickListener(v -> {
            selectedTimeframe = tf;
            refreshMarketData();
        });
        root.addView(button, new LinearLayout.LayoutParams(0, dp(48), 1f));
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xFF101C2B);
        getWindow().setNavigationBarColor(0xFF101C2B);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(12), dp(12), dp(24));
        root.setBackgroundColor(0xFFFFFFFF);

        TextView title = text("GOLD AI NUCLEAR", 25, true);
        title.setTextColor(0xFF10243A);
        root.addView(title);
        root.addView(text("XAUUSD • Live reference chart", 15, false));
        livePrice = text("XAUUSD  —", 26, true);
        livePrice.setTextColor(0xFF087443);
        root.addView(livePrice);
        feedStatus = text("Waiting for verified market feed…", 12, false);
        root.addView(feedStatus);
        LinearLayout timeframeRow = new LinearLayout(this);
        timeframeRow.setOrientation(LinearLayout.HORIZONTAL);
        chooseTimeframe(timeframeRow, "M1"); chooseTimeframe(timeframeRow, "M5");
        chooseTimeframe(timeframeRow, "M15"); chooseTimeframe(timeframeRow, "M30");
        root.addView(timeframeRow);
        LinearLayout timeframeRow2 = new LinearLayout(this);
        timeframeRow2.setOrientation(LinearLayout.HORIZONTAL);
        chooseTimeframe(timeframeRow2, "H1"); chooseTimeframe(timeframeRow2, "H4");
        chooseTimeframe(timeframeRow2, "D1");
        root.addView(timeframeRow2);
        section(root, "LIVE GOLD CHART • OANDA", "Live TradingView reference chart: OANDA:XAUUSD. Quotes can differ from JustMarkets.");
        root.addView(createLiveChart());
        section(root, "TIMEFRAMES", "Select M1 • M5 • M15 • M30 • H1 • H4 • D1 from the chart toolbar.");
        section(root, "SIGNAL ENGINE", "WAIT — the chart is visual reference only. Verified OHLC candles are not yet connected to the analysis engine.");
        section(root, "PENDING IDEAS", "BUY LIMIT / SELL LIMIT / BUY STOP / SELL STOP are not enabled until verified market data and broker specifications are available.");
        section(root, "DATA INTEGRITY", "No fabricated candles or prices. A disconnected or stale feed must never produce a trade signal.");
        scroll.addView(root);
        setContentView(scroll);
        refreshMarketData();
        refreshHandler.postDelayed(refreshTask, 60000L);
    }

    @Override public void onDestroy() {
        refreshHandler.removeCallbacksAndMessages(null);
        if (liveChart != null) {
            liveChart.stopLoading();
            liveChart.loadUrl("about:blank");
            liveChart.removeAllViews();
            liveChart.destroy();
            liveChart = null;
        }
        super.onDestroy();
    }
}