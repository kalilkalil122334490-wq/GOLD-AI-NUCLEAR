package com.goldainuclear.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Independent XAUUSD spot chart powered by TradingView's public chart widget.
 * This is a visual chart integration, not an OHLC API; automated signals remain disabled.
 */
public class MainActivity extends Activity {
    private TextView feedStatus;
    private WebView chartWebView;
    private String selectedTimeframe = "1";
    private boolean pageLoaded = false;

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

    private void chooseTimeframe(LinearLayout root, String label, String interval) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(12);
        button.setMinHeight(dp(42));
        button.setOnClickListener(v -> {
            if (interval.equals(selectedTimeframe)) return;
            selectedTimeframe = interval;
            feedStatus.setText("Loading TradingView XAUUSD Spot • " + label + "…");
            loadSpotChart();
        });
        root.addView(button, new LinearLayout.LayoutParams(0, dp(46), 1f));
    }

    private void loadSpotChart() {
        if (chartWebView == null) return;
        pageLoaded = false;
        String html = "<!doctype html><html><head><meta name='viewport' content='width=device-width, initial-scale=1, maximum-scale=1'>"
            + "<style>html,body,#tv_chart{margin:0;width:100%;height:100%;overflow:hidden;background:#fff}</style>"
            + "</head><body><div id='tv_chart'></div>"
            + "<script src='https://s3.tradingview.com/tv.js'></script><script>"
            + "new TradingView.widget({autosize:true,symbol:'FX_IDC:XAUUSD',interval:'" + selectedTimeframe
            + "',timezone:'Europe/Istanbul',theme:'light',style:'1',locale:'en',enable_publishing:false,"
            + "hide_top_toolbar:false,hide_legend:false,save_image:false,allow_symbol_change:false,"
            + "container_id:'tv_chart'});"
            + "</script></body></html>";
        chartWebView.loadDataWithBaseURL("https://www.tradingview.com", html, "text/html", "UTF-8", null);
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
        root.addView(text("XAUUSD SPOT • Independent TradingView chart", 14, true));
        feedStatus = text("Connecting to TradingView spot chart…", 11, false);
        root.addView(feedStatus);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        chooseTimeframe(row1, "M1", "1");
        chooseTimeframe(row1, "M5", "5");
        chooseTimeframe(row1, "M15", "15");
        chooseTimeframe(row1, "M30", "30");
        root.addView(row1);
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        chooseTimeframe(row2, "H1", "60");
        chooseTimeframe(row2, "H4", "240");
        chooseTimeframe(row2, "D1", "D");
        root.addView(row2);

        chartWebView = new WebView(this);
        chartWebView.getSettings().setJavaScriptEnabled(true);
        chartWebView.getSettings().setDomStorageEnabled(true);
        chartWebView.getSettings().setLoadsImagesAutomatically(true);
        chartWebView.setWebChromeClient(new WebChromeClient());
        chartWebView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                pageLoaded = true;
                feedStatus.setText("TradingView • FX_IDC:XAUUSD Spot • " + selectedTimeframe
                    + " • chart feed status is shown by the provider");
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request,
                    android.webkit.WebResourceError error) {
                if (request.isForMainFrame()) {
                    pageLoaded = false;
                    feedStatus.setText("CHART LOAD ERROR • Check internet connection or provider availability");
                }
            }
        });
        root.addView(chartWebView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(430)));

        section(root, "SIGNAL • WAIT",
            "BUY and SELL remain disabled. The TradingView embedded chart is visual market data; it does not provide this app with a verified OHLC API for independent multi-timeframe calculations.");
        section(root, "PENDING / LIVE TRADES",
            "Pending and live trade recommendations remain disabled until a separate verified XAUUSD Spot OHLC feed and tested risk engine are connected.");
        section(root, "DATA SOURCE",
            "Symbol: FX_IDC:XAUUSD (spot gold chart). Independent of your broker account. Quotes and availability are subject to TradingView's selected data provider; do not treat this embedded chart alone as an execution price.");

        scroll.addView(root);
        setContentView(scroll);
        loadSpotChart();
    }

    @Override public void onDestroy() {
        if (chartWebView != null) {
            chartWebView.stopLoading();
            chartWebView.destroy();
            chartWebView = null;
        }
        super.onDestroy();
    }
}
