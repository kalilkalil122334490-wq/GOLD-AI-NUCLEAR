package com.goldainuclear.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity {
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
        WebView chart = new WebView(this);
        chart.setBackgroundColor(0xFFFFFFFF);
        WebSettings settings = chart.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        chart.setWebChromeClient(new WebChromeClient());
        chart.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(520)));
        String html = "<!doctype html><html><head><meta name='viewport' content='width=device-width, initial-scale=1'>" +
            "<style>html,body,#tv{margin:0;width:100%;height:100%;background:#fff;overflow:hidden}</style></head><body>" +
            "<div id='tv'></div><script type='text/javascript' src='https://s3.tradingview.com/tv.js'></script>" +
            "<script>new TradingView.widget({'autosize':true,'symbol':'OANDA:XAUUSD','interval':'1'," +
            "'timezone':'Europe/Istanbul','theme':'light','style':'1','locale':'en'," +
            "'enable_publishing':false,'allow_symbol_change':false,'hide_top_toolbar':false," +
            "'hide_legend':false,'save_image':false,'container_id':'tv'," +
            "'studies':['STD;EMA','STD;RSI']});</script></body></html>";
        chart.loadDataWithBaseURL("https://www.tradingview.com/", html, "text/html", "UTF-8", null);
        return chart;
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
        section(root, "LIVE GOLD CHART • OANDA", "Live XAUUSD reference chart provided by TradingView. Quote may differ from your broker.");
        root.addView(createLiveChart());
        section(root, "TIMEFRAMES", "Use the chart timeframe selector: 1m • 5m • 15m • 30m • 1h • 4h • 1D");
        section(root, "SIGNAL ENGINE", "WAIT — the live chart is visual reference only. Verified OHLC feed is not yet connected to the analysis engine; no trade signal is invented.");
        section(root, "PENDING & MARKET ORDERS", "BUY / SELL and LIMIT / STOP recommendations remain disabled until verified candles, spread and broker contract specifications are available.");
        section(root, "STATUS", "Chart connection requires internet. If the chart does not load, check the phone connection and retry.");
        scroll.addView(root);
        setContentView(scroll);
    }

    @Override public void onDestroy() {
        // Release the embedded browser with the Activity lifecycle.
        super.onDestroy();
    }
}