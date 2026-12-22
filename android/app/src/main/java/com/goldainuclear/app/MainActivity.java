package com.goldainuclear.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.ViewGroup;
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

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xFF101C2B);
        getWindow().setNavigationBarColor(0xFF101C2B);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(24));
        root.setBackgroundColor(0xFFFFFFFF);

        TextView title = text("GOLD AI NUCLEAR", 25, true);
        title.setTextColor(0xFF10243A);
        root.addView(title);
        root.addView(text("XAUUSD • Market intelligence", 15, false));

        section(root, "MARKET CONNECTION", "DISCONNECTED — verified XM / MT5 feed is not connected. No live price is displayed.");
        section(root, "LIVE CHART", "Waiting for verified OHLC candles. Demo or fabricated candles are never shown.");
        section(root, "TIMEFRAMES", "M1  •  M5  •  M15  •  M30  •  H1  •  H4");
        section(root, "ANALYSIS", "EMA • RSI • ATR • MACD • ADX • Support / Resistance • Fibonacci");
        section(root, "SIGNAL ENGINE", "WAIT — no verified live market data. A trade signal will not be invented.");
        section(root, "RISK CONTROL", "Position sizing requires verified XM contract specifications, tick value and stop distance.");
        section(root, "SIGNAL VALIDITY", "Turkey time (Europe/Istanbul), issue time and expiry countdown will appear with verified signals.");
        section(root, "STATUS", "Android interface foundation. MT5 bridge, live chart streaming, news and push alerts are not yet connected.");

        scroll.addView(root);
        setContentView(scroll);
    }
}
