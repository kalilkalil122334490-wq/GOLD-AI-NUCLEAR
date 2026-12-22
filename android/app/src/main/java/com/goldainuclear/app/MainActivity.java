package com.goldainuclear.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.view.Gravity;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Independent XAUUSD spot chart powered by TradingView's public chart widget.
 * This is a visual chart integration, not an OHLC API; automated signals remain disabled.
 */
public class MainActivity extends Activity {
    private TextView feedStatus;
    private WebView chartWebView;
    private String selectedTimeframe = "1";
    private boolean pageLoaded = false;
    private TextView tradeRefreshStatus;

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView text(String value, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(0xFF17212B);
        view.setTextDirection(android.view.View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        view.setGravity(Gravity.RIGHT);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setPadding(dp(12), dp(9), dp(12), dp(9));
        // Force text to the available screen width so long descriptions wrap on phones.
        view.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        view.setLineSpacing(dp(2), 1.0f);
        view.setIncludeFontPadding(true);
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
            feedStatus.setText("جارٍ تحميل شارت الذهب XAUUSD • " + label + "…");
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
            + "',timezone:'Europe/Istanbul',theme:'light',style:'1',locale:'ar',enable_publishing:false,"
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
        root.addView(text("الذهب الفوري XAUUSD • شارت مباشر من TradingView", 14, true));
        section(root, "LIVE GOLD PRICE", "The current provider quote is displayed inside the live chart below. A separate verified quote feed is not connected, so this app will not copy or invent a price here.");
        feedStatus = text("جارٍ الاتصال بشارت الذهب الفوري…", 11, false);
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
                feedStatus.setText("CHART CONNECTED • FX_IDC:XAUUSD Spot • " + selectedTimeframe
                    + " • Quote status and availability are controlled by TradingView.");
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request,
                    android.webkit.WebResourceError error) {
                if (request.isForMainFrame()) {
                    pageLoaded = false;
                    feedStatus.setText("خطأ في تحميل الشارت • تحقق من الإنترنت أو توفر مزود البيانات");
                }
            }
        });
        root.addView(chartWebView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(430)));

        section(root, "التوصية الإجماعية • انتظار", "لن نصدر شراء أو بيع قبل وصول بيانات شموع موثوقة وحديثة إلى محرك التحليل. الشارت المباشر للعرض حالياً.");
        section(root, "التوصيات الفورية", "ستتضمن توصيات الشراء أو البيع: سعر الدخول، وقف الخسارة، ثلاثة أهداف، قوة الإشارة، توقيت إسطنبول ومدة الصلاحية بعد التحقق من البيانات.");
        section(root, "التوصيات المعلقة", "BUY LIMIT • SELL LIMIT • BUY STOP • SELL STOP\nEach setup will show its trigger, entry, stop-loss, targets, invalidation and expiry. Recommendations only; no broker orders.");
        root.addView(text("20 محللاً متخصصاً", 17, true));
        String[] analysts = { "1. اتجاه الأطر الزمنية المتعددة", "2. المتوسطات المتحركة EMA", "3. مؤشر القوة النسبية RSI", "4. زخم MACD", "5. قوة الاتجاه ADX", "6. التذبذب ATR", "7. نطاقات بولينجر", "8. مؤشر Stochastic", "9. مؤشر Williams %R", "10. زخم CCI", "11. الدعم والمقاومة", "12. مستويات فيبوناتشي", "13. نماذج الشموع اليابانية", "14. تأكيد الاختراق", "15. الاختراق الكاذب / مصيدة السيولة", "16. مناطق العرض والطلب", "17. حالة السوق", "18. تقييم المخاطرة والعائد", "19. مخاطر الأخبار الاقتصادية", "20. مراجعة سجل الصفقات" };
        StringBuilder analystStatus = new StringBuilder();
        for (String analyst : analysts) {
            if (analystStatus.length() > 0) analystStatus.append("\\n");
            analystStatus.append(analyst).append("  —  WAITING");
        }
        section(root, "ANALYST STATUS • 20 SPECIALISTS", analystStatus.toString()
            + "\\nAll specialists remain inactive until fresh, verified XAUUSD OHLC candles are connected.");
        section(root, "رادار الأخبار الاقتصادية", "مصدر الأخبار غير متصل حالياً. يلزم ربط أخبار الدولار والفيدرالي والتضخم والوظائف بمواعيد موثوقة قبل تفعيل التنبيهات.");
        section(root, "إدارة الصفقات", "Open and pending recommendations will be rechecked only after a validated market feed is connected. No prices or trade states are invented.");
        Button refreshTrades = new Button(this);
        refreshTrades.setText("تحديث / إعادة فحص الصفقات");
        refreshTrades.setAllCaps(false);
        refreshTrades.setOnClickListener(v -> {
            if (!pageLoaded) { tradeRefreshStatus.setText("لم يكتمل تحميل الشارت. لا يمكن إعادة فحص الصفقات."); return; }
            tradeRefreshStatus.setText("تعذرت إعادة الفحص: لا يوجد مصدر شموع موثوق. لم تتغير سجلات الصفقات.");
            Toast.makeText(this, "لا يوجد مصدر شموع موثوق؛ لم يتم تحديث الصفقات", Toast.LENGTH_LONG).show();
        });
        root.addView(refreshTrades, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        tradeRefreshStatus = text("حالة فحص الصفقات: بانتظار مصدر بيانات موثوق.", 12, false);
        root.addView(tradeRefreshStatus);
        section(root, "مصدر البيانات", "Symbol: FX_IDC:XAUUSD (spot gold chart), independent of your JustMarkets account. Quote availability is controlled by TradingView. The embedded chart is not a broker execution price or an OHLC feed for automated analysis.");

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
