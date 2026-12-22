package com.goldainuclear.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.view.Gravity;
import android.view.View;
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

        LinearLayout app = new LinearLayout(this);
        app.setOrientation(LinearLayout.VERTICAL);
        app.setBackgroundColor(0xFFFFFFFF);
        app.setPadding(dp(10), dp(6), dp(10), dp(8));

        TextView title = text("GOLD AI NUCLEAR", 23, true);
        title.setTextColor(0xFF10243A);
        app.addView(title);
        app.addView(text("تحليل الذهب الفوري XAUUSD", 14, true));

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        Button chartTab = new Button(this);
        chartTab.setText("الشارت");
        chartTab.setAllCaps(false);
        Button signalsTab = new Button(this);
        signalsTab.setText("شاشة التوصيات");
        signalsTab.setAllCaps(false);
        tabs.addView(chartTab, new LinearLayout.LayoutParams(0, dp(48), 1f));
        tabs.addView(signalsTab, new LinearLayout.LayoutParams(0, dp(48), 1f));
        app.addView(tabs);

        ScrollView chartScroll = new ScrollView(this);
        LinearLayout chartScreen = new LinearLayout(this);
        chartScreen.setOrientation(LinearLayout.VERTICAL);
        chartScreen.setPadding(0, dp(4), 0, dp(12));
        chartScreen.addView(text("الذهب الفوري XAUUSD • شارت مباشر من TradingView", 14, true));
        section(chartScreen, "السعر المباشر", "السعر الحالي يظهر داخل الشارت من مزود TradingView. لا يوجد حالياً مصدر مستقل موثوق للسعر والشموع، لذلك لن نعرض سعراً منسوخاً أو مخمّناً.");
        feedStatus = text("جارٍ الاتصال بشارت الذهب الفوري…", 11, false);
        chartScreen.addView(feedStatus);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        chooseTimeframe(row1, "M1", "1");
        chooseTimeframe(row1, "M5", "5");
        chooseTimeframe(row1, "M15", "15");
        chooseTimeframe(row1, "M30", "30");
        chartScreen.addView(row1);
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        chooseTimeframe(row2, "H1", "60");
        chooseTimeframe(row2, "H4", "240");
        chooseTimeframe(row2, "D1", "D");
        chartScreen.addView(row2);

        chartWebView = new WebView(this);
        chartWebView.getSettings().setJavaScriptEnabled(true);
        chartWebView.getSettings().setDomStorageEnabled(true);
        chartWebView.getSettings().setLoadsImagesAutomatically(true);
        chartWebView.setWebChromeClient(new WebChromeClient());
        chartWebView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                pageLoaded = true;
                feedStatus.setText("تم تحميل صفحة الشارت • FX_IDC:XAUUSD Spot • " + selectedTimeframe
                    + " • هذا لا يؤكد وصول بيانات السعر أو الشموع. خطوط التحليل تنتظر مصدر OHLC موثوق.");
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request,
                    android.webkit.WebResourceError error) {
                if (request.isForMainFrame()) {
                    pageLoaded = false;
                    feedStatus.setText("تعذر تحميل الشارت • تحقق من الإنترنت أو توفر مزود البيانات");
                }
            }
        });
        chartScreen.addView(chartWebView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(430)));
        chartScroll.addView(chartScreen);

        ScrollView signalsScroll = new ScrollView(this);
        LinearLayout signalsScreen = new LinearLayout(this);
        signalsScreen.setOrientation(LinearLayout.VERTICAL);
        signalsScreen.setPadding(0, dp(4), 0, dp(12));
        section(signalsScreen, "التوصية الإجماعية • انتظار", "حالة التوصية الآن: انتظار. لن نصدر شراء أو بيع قبل وصول بيانات شموع XAUUSD موثوقة وحديثة إلى محرك التحليل.");
        section(signalsScreen, "التوصيات الفورية", "عند تفعيل مصدر البيانات ستظهر هنا توصيات BUY أو SELL مع سعر الدخول ووقف الخسارة والأهداف الثلاثة وقوة الإشارة وتوقيت إسطنبول ومدة الصلاحية والعد التنازلي.");
        section(signalsScreen, "التوصيات المعلقة", "ستظهر هنا أوامر مقترحة BUY LIMIT وSELL LIMIT وBUY STOP وSELL STOP، مع سعر التفعيل والدخول ووقف الخسارة والأهداف والإلغاء ووقت الانتهاء. هذه توصيات فقط ولا تنفذ أوامر على حساب الوسيط.");
        signalsScreen.addView(text("لجنة التحليل • 20 محللاً متخصصاً", 17, true));
        String[] analysts = { "1. اتجاه الأطر الزمنية المتعددة", "2. المتوسطات المتحركة EMA", "3. مؤشر القوة النسبية RSI", "4. زخم MACD", "5. قوة الاتجاه ADX", "6. التذبذب ATR", "7. نطاقات بولينجر", "8. مؤشر Stochastic", "9. مؤشر Williams %R", "10. زخم CCI", "11. الدعم والمقاومة", "12. مستويات فيبوناتشي", "13. نماذج الشموع اليابانية", "14. تأكيد الاختراق", "15. الاختراق الكاذب / مصيدة السيولة", "16. مناطق العرض والطلب", "17. حالة السوق", "18. تقييم المخاطرة والعائد", "19. مخاطر الأخبار الاقتصادية", "20. مراجعة سجل الصفقات" };
        StringBuilder analystStatus = new StringBuilder();
        for (String analyst : analysts) {
            if (analystStatus.length() > 0) analystStatus.append("\n");
            analystStatus.append(analyst).append("  —  بانتظار البيانات");
        }
        section(signalsScreen, "حالة المحللين", analystStatus.toString()
            + "\nلن يبدأ التحليل قبل ربط شموع XAUUSD حديثة وموثوقة.");
        section(signalsScreen, "رادار الأخبار الاقتصادية", "مصدر الأخبار غير متصل حالياً. لن نعرض تنبيهات أخبار غير متحققة.");
        section(signalsScreen, "إدارة الصفقات", "ستظهر هنا التوصيات النشطة والمعلقة والمفعّلة والمنتهية وسجل النتائج بعد ربط مصدر سوق موثوق. لا توجد صفقات حقيقية مسجلة حالياً.");
        Button refreshTrades = new Button(this);
        refreshTrades.setText("تحديث / إعادة فحص الصفقات");
        refreshTrades.setAllCaps(false);
        refreshTrades.setOnClickListener(v -> {
            if (!pageLoaded) { tradeRefreshStatus.setText("لم يكتمل تحميل الشارت. لا يمكن إعادة فحص الصفقات."); return; }
            tradeRefreshStatus.setText("تعذرت إعادة الفحص: لا يوجد مصدر شموع موثوق. لم تتغير سجلات الصفقات.");
            Toast.makeText(this, "لا يوجد مصدر شموع موثوق؛ لم يتم تحديث الصفقات", Toast.LENGTH_LONG).show();
        });
        signalsScreen.addView(refreshTrades, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        tradeRefreshStatus = text("حالة فحص الصفقات: بانتظار مصدر بيانات موثوق.", 12, false);
        signalsScreen.addView(tradeRefreshStatus);
        section(signalsScreen, "مصدر البيانات", "الشارت FX_IDC:XAUUSD للذهب الفوري ومستقل عن حساب JustMarkets. الشارت للعرض فقط وليس مصدراً لشموع OHLC التي يحتاجها محرك التوصيات.");
        signalsScroll.addView(signalsScreen);

        chartTab.setOnClickListener(v -> {
            chartScroll.setVisibility(View.VISIBLE);
            signalsScroll.setVisibility(View.GONE);
        });
        signalsTab.setOnClickListener(v -> {
            chartScroll.setVisibility(View.GONE);
            signalsScroll.setVisibility(View.VISIBLE);
            signalsScroll.scrollTo(0, 0);
        });

        app.addView(chartScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        app.addView(signalsScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        signalsScroll.setVisibility(View.GONE);
        setContentView(app);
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
