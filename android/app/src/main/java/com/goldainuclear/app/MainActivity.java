package com.goldainuclear.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.app.Activity;
import android.os.Bundle;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.Calendar;
import org.json.JSONArray;
import org.json.JSONObject;

/** Android XAUUSD spot dashboard. Uses free Biquote MT5-derived indicative quotes and OHLC, not broker execution data. */
public class MainActivity extends Activity {
    private XausSpotFeed feed;
    private CandlestickChartView chart;
    private TextView priceView, feedStatus, signalView, signalDetails, analystView, candleExpertView;
    private TextView homeSignalView, homeSignalDetails, homeSignalExpiry;
    private TextView tradeRefreshStatus, signalExpiryView, historyView, newsView, pendingCalibrationView, smartCalculatorView, liquidityRadarView;
    private GoldNewsFeed.Snapshot latestNews;
    private final Runnable newsRefreshTask = new Runnable() { @Override public void run() { GoldNewsFeed.fetch(snapshot -> { latestNews=snapshot; if(newsView!=null) newsView.setText(snapshot.text); }); uiHandler.postDelayed(this, 15L*60L*1000L); } };
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable liquidityRadarTask = new Runnable() { @Override public void run() {
        if(liquidityRadarView!=null) liquidityRadarView.setText(GoldLiquidityRadar.report(System.currentTimeMillis(),feed==null?null:feed.getCandles("M1")));
        uiHandler.postDelayed(this,1000L);
    }};
    private static final String NOTIFICATION_CHANNEL = "gold_signals";
    private String lastSignalDirection = "WAIT";
    private long signalExpiresAt = 0L;
    private android.content.SharedPreferences signalPrefs;
    private final Runnable countdownTask = new Runnable() {
        @Override public void run() {
            if (signalExpiryView == null || signalExpiresAt == 0L) return;
            long left = signalExpiresAt - System.currentTimeMillis();
            if (left <= 0L) {
                signalExpiryView.setText("انتهت صلاحية التوصية • انتظر إشارة جديدة");
                if(signalView!=null){signalView.setText("محايد • انتهت صلاحية الإشارة");signalView.setTextColor(0xFF64748B);}
                if(signalDetails!=null)signalDetails.setText("انتهت مدة التوصية الأصلية؛ لا تستخدم مستوياتها كدخول حالي.");
                lastSignalDirection="WAIT";
                signalExpiresAt=0L;
                if(signalPrefs!=null)signalPrefs.edit().putString("last_direction","WAIT").putLong("expires_at",0L)
                    .putString("last_terminal_status","EXPIRED").apply();
                if(historyView!=null)historyView.setText(loadSignalHistory());
                syncHomeSignal();
                return;
            }
            long seconds = left / 1000L;
            signalExpiryView.setText("الصلاحية المتبقية: " + String.format(Locale.US, "%02d:%02d", seconds / 60L, seconds % 60L) + " • مدة الإشارة 15 دقيقة");
            syncHomeSignal();
            uiHandler.postDelayed(this, 1000L);
        }
    };
    private String selectedTimeframe="M15";
    private double latestPrice=Double.NaN;
    private double latestBid=Double.NaN, latestAsk=Double.NaN, latestSpread=Double.NaN;
    private long latestQuoteTime=0;
    private boolean hasLiveQuote=false;
    private long lastSignalEvaluationWallMs=0L;

    private android.widget.EditText calcInput(String hint){
        android.widget.EditText e=new android.widget.EditText(this);
        e.setSingleLine(true);e.setHint(hint);e.setHintTextColor(0xFF9AAABD);
        e.setTextColor(0xFFE5EDF7);e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL|android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
        e.setPadding(dp(12),dp(8),dp(12),dp(8));
        e.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFFFD166));
        calculatorFieldLayout(e);return e;
    }
    private void calculatorFieldLayout(android.view.View v){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(52));
        p.setMargins(0,dp(3),0,dp(3));v.setLayoutParams(p);
    }

    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
    private TextView text(String value,int size,boolean bold){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(0xFFE5EDF7);
        t.setTextDirection(android.view.View.TEXT_DIRECTION_FIRST_STRONG_RTL);t.setGravity(Gravity.RIGHT);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        t.setPadding(dp(12),dp(8),dp(12),dp(8));
        t.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));
        t.setLineSpacing(dp(2),1f);return t;
    }
    private void section(LinearLayout root,String heading,String detail){
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setBackgroundColor(0xFF17263A);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins(0,dp(6),0,dp(6));card.setLayoutParams(p);
        card.addView(text(heading,16,true));card.addView(text(detail,13,false));root.addView(card);
    }
    private void setTimeframe(String tf){
        selectedTimeframe=tf;
        feedStatus.setText("جارٍ تحديث شموع الذهب • "+tf+" ...");
        feed.setTimeframe(tf);
        refreshChartFromStore();
    }
    private void addTimeframe(LinearLayout row,String label,String tf){
        Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(12);b.setTextColor(0xFFEAF2FC);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF24364D));
        row.addView(b,new LinearLayout.LayoutParams(0,dp(46),1f));
        b.setOnClickListener(v->setTimeframe(tf));
    }
    private TimeZone brokerTimeZone(long seconds){
        // XM server clock follows Eastern European seasonal time:
        // EET (UTC+2) in winter and EEST (UTC+3) in summer.
        return TimeZone.getTimeZone("Europe/Athens");
    }
    private String localTime(long seconds){
        SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.getDefault());
        TimeZone zone=TimeZone.getTimeZone("Europe/Istanbul");f.setTimeZone(zone);
        return f.format(new Date(seconds*1000L))+" • توقيت تركيا (Europe/Istanbul)";
    }
    private void refreshChartFromStore(){
        if(feed==null)return;
        java.util.List<XausSpotFeed.Candle> candles=feed.getCandles(selectedTimeframe);
        if(chart!=null)chart.setMarketData(candles,hasLiveQuote?latestPrice:Double.NaN,selectedTimeframe);
        updateCandleExpert();
    }

    /** Exchange-market candle education and evidence report; never a binary-options or trade-execution signal. */
    private void updateCandleExpert(){
        if(candleExpertView==null || feed==null)return;
        StringBuilder report=new StringBuilder("تحليل سوق البورصة • XAUUSD\n");
        report.append("المصدر الحالي: بيانات Biquote الاسترشادية؛ ليست تغذية XM مؤكدة. لا تُرسل أوامر تداول.\n");
        String[] frames={"M1","M5","M15","M30","H1","H4","D1"};
        for(String tf:frames){
            report.append("\n━━━━━━━━ ").append(tf);
            if(tf.equals(selectedTimeframe))report.append(" • الإطار المختار");
            report.append(" ━━━━━━━━\n");
            report.append(JapaneseCandleExpert.analyze(feed.getCandles(tf),tf)).append("\n");
        }
        candleExpertView.setText(report.toString());
    }

    private void syncHomeSignal(){
        if(homeSignalView==null || signalView==null)return;
        homeSignalView.setText(signalView.getText());
        homeSignalView.setTextColor(signalView.getCurrentTextColor());
        if(homeSignalDetails!=null && signalDetails!=null)homeSignalDetails.setText(signalDetails.getText());
        if(homeSignalExpiry!=null && signalExpiryView!=null)homeSignalExpiry.setText(signalExpiryView.getText());
    }
    private static String pendingTypeArabic(PendingOrderPlan.Type type){
        switch(type){
            case BUY_LIMIT:return "شراء محدد (BUY LIMIT)";
            case SELL_LIMIT:return "بيع محدد (SELL LIMIT)";
            case BUY_STOP:return "شراء إيقاف (BUY STOP)";
            case SELL_STOP:return "بيع إيقاف (SELL STOP)";
            default:return type.name();
        }
    }
    private static String pendingStatusArabic(String status){
        if(PendingOrderPlan.Status.PENDING.name().equals(status))return "معلّق بانتظار التفعيل";
        if(PendingOrderPlan.Status.ACTIVATED.name().equals(status))return "مُفعّل • متابعة الصفقة";
        if(PendingOrderPlan.Status.COMPLETED.name().equals(status))return "مكتمل";
        if(PendingOrderPlan.Status.CANCELLED.name().equals(status))return "ملغى";
        if(PendingOrderPlan.Status.EXPIRED.name().equals(status))return "انتهت صلاحية الدخول";
        return status;
    }
    private boolean statsKeyMatches(String saved,String current){
        return saved!=null && saved.equals(current);
    }
    /** Historical M15 calibration and local informational pending-plan lifecycle. */
    private void updatePendingShadowCalibration(java.util.List<XausSpotFeed.Candle> candles){
        if(pendingCalibrationView==null)return;
        android.content.SharedPreferences prefs=getSharedPreferences("gold_pending_plans",MODE_PRIVATE);
        StringBuilder out=new StringBuilder("محاكاة OHLC استرشادية M15 • لا تتضمن سبريد تاريخي/انزلاق XM • لا تُرسل أوامر إلى XM/MT5\n");
        double atr=PendingOrderShadowSimulator.latestCompletedAtr(candles);
        for(PendingOrderPlan.Type type:PendingOrderPlan.Type.values()){
            String key=type.name(),prefix=key+"_";
            try{
                PendingOrderShadowSimulator.Stats historical=PendingOrderShadowSimulator.replay(candles,type,"M15",1);
                String savedStrategy=prefs.getString(prefix+"calibrationStrategy","");
                if(!statsKeyMatches(savedStrategy,historical.strategyId)){
                    prefs.edit().remove(prefix+"issued").remove(prefix+"expires")
                        .remove(prefix+"wins").remove(prefix+"losses").remove(prefix+"status")
                        .remove(prefix+"outcome").remove(prefix+"trigger").remove(prefix+"stop")
                        .remove(prefix+"invalidation").remove(prefix+"tp1").remove(prefix+"tp2")
                        .remove(prefix+"tp3").remove(prefix+"tp4").remove(prefix+"tp5").remove(prefix+"tp6")
                        .remove(prefix+"sourceBar").remove(prefix+"highestTarget")
                        .putInt(prefix+"liveWins",0).putInt(prefix+"liveLosses",0)
                        .putString(prefix+"calibrationStrategy",historical.strategyId).apply();
                }
                int liveWins=prefs.getInt(prefix+"liveWins",0),liveLosses=prefs.getInt(prefix+"liveLosses",0);
                PendingOrderShadowSimulator.Stats stats=new PendingOrderShadowSimulator.Stats(type,"M15",1,
                    historical.wins+liveWins,historical.losses+liveLosses,
                    historical.ambiguous,historical.noTrigger,historical.insufficient);
                TradeWinProbabilityGate.Result probability=stats.probability();
                long issued=prefs.getLong(prefix+"issued",0L);
                long lastClosedBar=candles!=null && candles.size()>1
                    ?candles.get(candles.size()-2).timestamp:0L;
                if(issued>0L){
                    String oldStatus=prefs.getString(prefix+"status",PendingOrderPlan.Status.PENDING.name());
                    String oldOutcome=prefs.getString(prefix+"outcome","OPEN");
                    boolean terminal=PendingOrderPlan.Status.CANCELLED.name().equals(oldStatus)
                        ||PendingOrderPlan.Status.EXPIRED.name().equals(oldStatus)
                        ||"STOP_LOSS_HIT".equals(oldOutcome)||PendingOrderPlan.Status.COMPLETED.name().equals(oldStatus);
                    long issuedBar=prefs.getLong(prefix+"sourceBar",0L);
                    if(terminal && lastClosedBar>issuedBar){
                        prefs.edit().remove(prefix+"issued").remove(prefix+"expires")
                            .remove(prefix+"wins").remove(prefix+"losses").remove(prefix+"status")
                            .remove(prefix+"outcome").remove(prefix+"trigger").remove(prefix+"stop").remove(prefix+"invalidation")
                            .remove(prefix+"tp1").remove(prefix+"tp2").remove(prefix+"tp3")
                            .remove(prefix+"tp4").remove(prefix+"tp5").remove(prefix+"tp6")
                            .remove(prefix+"sourceBar").remove(prefix+"highestTarget").apply();
                        issued=0L;
                    }
                }
                PendingOrderPlan plan=null;
                if(issued==0L && probability.eligible && hasLiveQuote && Double.isFinite(atr) && atr>0){
                    plan=PendingOrderPlanFactory.create(type,stats,candles,latestBid,latestAsk,atr,System.currentTimeMillis(),
                        "دخول مبني على قمة/قاع مؤكد ودعم/مقاومة مع فلتر ذيل سحب سيولة/استرداد مستوى من OHLC؛ ATR للوقف فقط",
                        "إلغاء إذا تجاوز السعر شرط الإبطال قبل التفعيل أو انتهت الصلاحية");
                    prefs.edit().putLong(prefix+"issued",plan.issuedAtMillis)
                        .putLong(prefix+"expires",plan.expiresAtMillis)
                        .putLong(prefix+"sourceBar",lastClosedBar)
                        .putString(prefix+"calibrationStrategy",stats.strategyId)
                        .putInt(prefix+"wins",stats.wins).putInt(prefix+"losses",stats.losses)
                        .putString(prefix+"status",PendingOrderPlan.Status.PENDING.name())
                        .putString(prefix+"outcome","OPEN").putInt(prefix+"highestTarget",0)
                        .putFloat(prefix+"trigger",(float)plan.trigger).putFloat(prefix+"stop",(float)plan.stop)
                        .putFloat(prefix+"invalidation",(float)plan.invalidationPrice)
                        .putFloat(prefix+"tp1",(float)plan.tp1).putFloat(prefix+"tp2",(float)plan.tp2)
                        .putFloat(prefix+"tp3",(float)plan.tp3).putFloat(prefix+"tp4",(float)plan.tp4)
                        .putFloat(prefix+"tp5",(float)plan.tp5).putFloat(prefix+"tp6",(float)plan.tp6)
                        .apply();
                } else if(issued>0L){
                    int issueWins=prefs.getInt(prefix+"wins",0),issueLosses=prefs.getInt(prefix+"losses",0);
                    PendingOrderCalibration.Result savedCalibration=PendingOrderCalibration.evaluate(type,issueWins,issueLosses);
                    if(savedCalibration.eligible()){
                        plan=new PendingOrderPlan(type,savedCalibration,
                            prefs.getFloat(prefix+"trigger",Float.NaN),prefs.getFloat(prefix+"stop",Float.NaN),
                            prefs.getFloat(prefix+"invalidation",Float.NaN),prefs.getFloat(prefix+"tp1",Float.NaN),prefs.getFloat(prefix+"tp2",Float.NaN),
                            prefs.getFloat(prefix+"tp3",Float.NaN),prefs.getFloat(prefix+"tp4",Float.NaN),
                            prefs.getFloat(prefix+"tp5",Float.NaN),prefs.getFloat(prefix+"tp6",Float.NaN),
                            issued,prefs.getLong(prefix+"expires",0L),
                            "دخول مبني على قمة/قاع مؤكد ودعم/مقاومة مع فلتر سحب السيولة والاختراق الكاذب؛ ATR للوقف فقط",
                            "إلغاء عند كسر مستوى الإبطال قبل التفعيل أو انتهاء صلاحية الدخول");
                        PendingOrderPlan.Status status=PendingOrderPlan.Status.valueOf(
                            prefs.getString(prefix+"status",PendingOrderPlan.Status.PENDING.name()));
                        if(status==PendingOrderPlan.Status.PENDING && hasLiveQuote){
                            status=plan.evaluate(latestBid,latestAsk,System.currentTimeMillis());
                            prefs.edit().putString(prefix+"status",status.name()).apply();
                        }
                        if(status==PendingOrderPlan.Status.ACTIVATED && hasLiveQuote){
                            boolean buy=PendingOrderPlan.isBuy(type);
                            String outcome=prefs.getString(prefix+"outcome","OPEN");
                            int highestTarget=prefs.getInt(prefix+"highestTarget",0);
                            PendingPlanOutcomeTracker.Result transition=PendingPlanOutcomeTracker.evaluate(
                                buy,buy?latestBid:latestAsk,plan.stop,
                                new double[]{plan.tp1,plan.tp2,plan.tp3,plan.tp4,plan.tp5,plan.tp6},
                                highestTarget,outcome);
                            if(transition.changed){
                                android.content.SharedPreferences.Editor update=prefs.edit()
                                    .putInt(prefix+"highestTarget",transition.highestTarget)
                                    .putString(prefix+"outcome",transition.outcome);
                                if(transition.completed)
                                    update.putString(prefix+"status",PendingOrderPlan.Status.COMPLETED.name());
                                if(transition.lossIncrement>0){
                                    liveLosses+=transition.lossIncrement;
                                    update.putInt(prefix+"liveLosses",liveLosses);
                                }
                                if(transition.winIncrement>0){
                                    liveWins+=transition.winIncrement;
                                    update.putInt(prefix+"liveWins",liveWins);
                                }
                                update.apply();
                            }
                        }
                    }
                }
                out.append(pendingTypeArabic(type)).append(": ").append(stats.wins).append(" نجاح / ")
                   .append(stats.losses).append(" خسارة • Wilson 95%: ").append(probability.lowerBoundText)
                   .append(" • عينات محسومة: ").append(stats.completedSamples())
                   .append(" • ملتبسة مستبعدة: ").append(historical.ambiguous)
                   .append(" • تفعّلت ولم تُحسم: ").append(historical.insufficient)
                   .append(" • بلا تفعيل: ").append(historical.noTrigger).append("\n");
                if(plan!=null){
                    String status=prefs.getString(prefix+"status",PendingOrderPlan.Status.PENDING.name());
                    String outcome=prefs.getString(prefix+"outcome","OPEN");
                    out.append("  الحالة: ").append(pendingStatusArabic(status)).append(" • نتيجة التفعيل: ").append(outcome)
                       .append(" • سعر التفعيل: ").append(fmt(plan.trigger))
                       .append(" • SL: ").append(fmt(plan.stop))
                       .append(" • الأهداف المحققة: ").append(prefs.getInt(prefix+"highestTarget",0)).append("/6")
                       .append(" • الإبطال قبل التفعيل: ").append(Double.isFinite(plan.invalidationPrice)?fmt(plan.invalidationPrice):"وقف الخسارة").append("\n")
                       .append("  TP1 ").append(fmt(plan.tp1)).append(" | TP2 ").append(fmt(plan.tp2))
                       .append(" | TP3 ").append(fmt(plan.tp3)).append("\n")
                       .append("  TP4 ").append(fmt(plan.tp4)).append(" | TP5 ").append(fmt(plan.tp5))
                       .append(" | TP6 ").append(fmt(plan.tp6)).append("\n");
                    if(PendingOrderPlan.Status.PENDING.name().equals(status)){
                        long left=Math.max(0L,plan.expiresAtMillis-System.currentTimeMillis());
                        out.append("  انتهاء الصلاحية: ").append(localTime(plan.expiresAtMillis/1000L))
                           .append(" • المتبقي: ").append(String.format(Locale.US,"%02d:%02d",
                               left/60000L,(left/1000L)%60L)).append("\n");
                    }
                } else if(!probability.eligible){
                    out.append("  لا تُعرض خطة: يلزم 50 عينة محسومة وحد Wilson السفلي 95% ≥80%.\n");
                } else if(issued>0L){
                    out.append("  توجد خطة محفوظة؛ لم تُستعد لأن معايرتها عند الإصدار غير مؤهلة.\n");
                } else {
                    out.append("  لا توجد خطة جديدة: يلزم سعر حي وATR مكتمل.\n");
                }
            }catch(Exception error){
                out.append(key).append(": تعذر التحقق من سجل OHLC؛ لا تُنشأ خطة.\n");
            }
        }
        pendingCalibrationView.setText(out.toString());
    }

    private void updateSmartCalculator(SampledSignalEngine.Result r){
        if(smartCalculatorView==null)return;
        if(!hasLiveQuote || !Double.isFinite(latestPrice) || latestPrice<=0){
            smartCalculatorView.setText("الحالة: WAIT • السعر الحي غير متاح أو قديم.\nلن نحسب خطة دخول من سعر غير موثوق.\n"+r.diagnostics);
            return;
        }
        String direction=null, detail=r.detail;
        double entry=Double.NaN,stop=Double.NaN;
        double[] targets=new double[6];
        if(("BUY".equals(lastSignalDirection)||"SELL".equals(lastSignalDirection)) && signalExpiresAt>System.currentTimeMillis()){
            direction=lastSignalDirection;
            entry=savedSignalDouble("active_entry",Double.NaN);
            stop=savedSignalDouble("active_stop",Double.NaN);
            for(int i=0;i<6;i++)targets[i]=savedSignalDouble("active_target"+(i+1),Double.NaN);
            if(signalPrefs!=null)detail=signalPrefs.getString("active_details",detail);
        }else if("BUY".equals(r.direction)||"SELL".equals(r.direction)){
            direction=r.direction;entry=r.entry;stop=r.stop;
            targets=new double[]{r.target1,r.target2,r.target3,r.target4,r.target5,r.target6};
        }
        if(direction==null || !Double.isFinite(entry) || !Double.isFinite(stop)){
            smartCalculatorView.setText("المحلل الذكي: WAIT\nالسعر الحالي: "+fmt(latestPrice)
                +"\nالسبب: "+r.detail+"\n\nقراءة البيانات: "+r.diagnostics
                +"\nلا تُنشأ مستويات دخول أو أهداف حتى تتفق الأدلة الفنية.");
            return;
        }
        String side="BUY".equals(direction)?"شراء BUY":"بيع SELL";
        StringBuilder out=new StringBuilder("المحلل الذكي: ").append(side)
            .append(" • قوة توافق فني فقط ").append(Math.round(r.confidence*100)).append("/100")
            .append("\nالسعر المرجعي الحي: ").append(fmt(latestPrice))
            .append("\nالدخول المحسوب: ").append(fmt(entry))
            .append("\nوقف الخسارة ATR: ").append(fmt(stop));
        for(int i=0;i<6;i++)out.append("\nTP").append(i+1).append(": ").append(fmt(targets[i]));
        out.append("\n\nأسباب التحليل: ").append(detail)
            .append("\n\n").append(r.diagnostics)
            .append("\n\nملاحظة: هذه مستويات تحليلية وليست أوامر تنفيذ. حساب اللوت والربح النقدي والهامش يتطلب مواصفات عقد XM وقيمة التحويل المؤكدة.");
        smartCalculatorView.setText(out.toString());
    }

    private void updateSignal(){
        if(feed==null||signalView==null)return;
        java.util.List<XausSpotFeed.Candle> m1=feed.getCandles("M1");
        java.util.List<XausSpotFeed.Candle> m5=feed.getCandles("M5");
        java.util.List<XausSpotFeed.Candle> m15=feed.getCandles("M15");
        updatePendingShadowCalibration(m15);
        java.util.List<XausSpotFeed.Candle> m30=feed.getCandles("M30");
        java.util.List<XausSpotFeed.Candle> h1=feed.getCandles("H1");
        java.util.List<XausSpotFeed.Candle> h4=feed.getCandles("H4");
        java.util.List<XausSpotFeed.Candle> d1=feed.getCandles("D1");
        evaluateSignalOutcomes();
        int[] completedOutcomes=completedTradeOutcomes();
        SampledSignalEngine.Result r=SampledSignalEngine.consensus(
            m1,m5,m15,m30,h1,h4,d1,latestBid,latestAsk,latestSpread,latestPrice,latestQuoteTime,
            completedOutcomes[0],completedOutcomes[1]);
        updateSmartCalculator(r);\n        if(analystView!=null) analystView.setText(JapaneseCandleExpert.analyze(m15,"M15"));
        if(!hasLiveQuote){
            // A feed outage is not a new WAIT signal. Preserve an unexpired recommendation
            // visibly and keep its wall-clock expiry countdown running without fresh quotes.
            long nowMillis=System.currentTimeMillis();
            if(("BUY".equals(lastSignalDirection)||"SELL".equals(lastSignalDirection)) && signalExpiresAt>nowMillis){
                String side="BUY".equals(lastSignalDirection)?"شراء":"بيع";
                signalView.setText("توصية قائمة • "+side+" (انقطاع مؤقت في السعر)");
                signalView.setTextColor("BUY".equals(lastSignalDirection)?0xFF35C477:0xFFFF6666);
                if(signalDetails!=null)signalDetails.setText(signalPrefs.getString("active_details","التوصية محفوظة حتى الإبطال أو انتهاء الصلاحية.")
                    +"\nتنبيه: السعر الحي منقطع حالياً؛ لا تعتمد على مستوياتها قبل عودة التحديث.");
                if(signalExpiryView!=null){uiHandler.removeCallbacks(countdownTask);uiHandler.post(countdownTask);}
            } else {
                signalView.setText("التوصية الحالية: انتظار البيانات");
                signalView.setTextColor(0xFF64748B);
                signalDetails.setText("لا يوجد سعر حي مؤكد حالياً؛ لا دخول شراء أو بيع حتى عودة السعر والتحقق من الشموع.");
                if(signalExpiryView!=null)signalExpiryView.setText("الصلاحية: لا توجد توصية نشطة");
            }
            if(analystView!=null) analystView.setText(r.diagnostics+"\nحالة السعر: لا يوجد سعر حي مؤكد؛ لا تصدر توصية اعتماداً على البيانات المخزنة.");
            if(historyView!=null) historyView.setText(loadSignalHistory());
            syncHomeSignal();
            return;
        }
        // Once issued, keep the original signal and its levels until its stop/invalidation
        // is touched or its fixed expiry is reached. A later WAIT/opposite vote alone is not cancellation.
        long nowMillis=System.currentTimeMillis();
        if (("BUY".equals(lastSignalDirection) || "SELL".equals(lastSignalDirection)) && signalExpiresAt>nowMillis) {
            double fixedStop=savedSignalDouble("active_stop",Double.NaN);
            // A BUY position exits on Bid; a SELL position exits on Ask.
            boolean invalidated=("BUY".equals(lastSignalDirection) && hasLiveQuote && latestBid<=fixedStop)
                || ("SELL".equals(lastSignalDirection) && hasLiveQuote && latestAsk>=fixedStop);
            if (!invalidated) {
                String side="BUY".equals(lastSignalDirection)?"شراء":"بيع";
                signalView.setText("توصية قائمة • "+side+" (ثابتة حتى الإبطال أو الانتهاء)");
                signalView.setTextColor("BUY".equals(lastSignalDirection)?0xFF35C477:0xFFFF6666);
                if(signalDetails!=null){
                    double fixedEntry=savedSignalDouble("active_entry",Double.NaN);
                    double signedMove="BUY".equals(lastSignalDirection)?latestBid-fixedEntry:fixedEntry-latestAsk;
                    String priceState=Double.isFinite(fixedEntry)
                        ? "\nالسعر الحالي: "+fmt(latestPrice)+" • "+("BUY".equals(lastSignalDirection)?"التغير عن الدخول: ":"التغير عن الدخول: ")+fmt(signedMove)
                        : "";
                    signalDetails.setText(signalPrefs.getString("active_details","تم تثبيت التوصية الأصلية ومستوياتها.")
                        +"\nالحالة: توصية مباشرة نشطة وليست أمراً معلقاً؛ لم يُرسل أي أمر إلى XM/MT5."
                        +priceState+"\nتظل مستوياتها الأصلية ثابتة حتى تحقق الوقف أو أحد الأهداف أو انتهاء الصلاحية.");
                }
                if(signalExpiryView!=null){uiHandler.removeCallbacks(countdownTask);uiHandler.post(countdownTask);}
                if(analystView!=null)analystView.setText(r.diagnostics+"\nالتوصية القائمة محمية من الإلغاء بسبب اختلاف قراءة لاحقة.");
                if(historyView!=null)historyView.setText(loadSignalHistory());
                syncHomeSignal();
                return;
            }
            signalPrefs.edit().putString("last_direction","WAIT").putLong("expires_at",0L)
                .putString("last_terminal_status","INVALIDATED").putLong("invalidated_at",nowMillis).apply();
            lastSignalDirection="WAIT";signalExpiresAt=0L;
            uiHandler.removeCallbacks(countdownTask);
            signalView.setText("أُبطلت التوصية • تحقق شرط وقف الخسارة");
            signalView.setTextColor(0xFFFF6666);
            signalDetails.setText("تم إبطال التوصية السابقة لأن السعر وصل إلى مستوى الإبطال المحفوظ. لا تُستخدم مستوياتها بعد الآن.");
        } else if (("BUY".equals(lastSignalDirection) || "SELL".equals(lastSignalDirection)) && signalExpiresAt>0L) {
            signalPrefs.edit().putString("last_direction","WAIT").putLong("expires_at",0L)
                .putString("last_terminal_status","EXPIRED").apply();
            lastSignalDirection="WAIT";signalExpiresAt=0L;
        }
        String fingerprint=chartFingerprint();
        // Shadow-track candidate setups while the calibrated 80% gate is still warming up.
        // They remain WAIT in the UI and are not trading recommendations.
        if("WAIT".equals(r.direction) && r.candidateDirection!=null && !hasRecordedFingerprint(fingerprint) &&
           !hasPendingStrategyOutcome() && !fingerprint.equals("INSUFFICIENT")) {
            recordSignalOutcome(r.candidateDirection,r.entry,r.stop,r.target1,fingerprint);
        }
        boolean previouslyResolved=hasResolvedFingerprint(fingerprint);
        boolean actionable=!r.direction.equals("WAIT") && !previouslyResolved;
        if(!actionable){
            lastSignalDirection="WAIT"; signalExpiresAt=0L;
            signalPrefs.edit().putString("last_direction","WAIT").putLong("expires_at",0L).apply();
            uiHandler.removeCallbacks(countdownTask);
            if(signalExpiryView!=null) signalExpiryView.setText("الصلاحية: لا توجد توصية نشطة");
            signalView.setText("التوصية الحالية: محايد");
            signalView.setTextColor(0xFF64748B);
            signalDetails.setText(previouslyResolved
                ? "تم تسجيل نتيجة هذا النمط السعري سابقاً؛ منعنا تكرار الدخول على الرسم نفسه. ننتظر تغير بنية الشارت."
                : r.detail+"\nالإشارة ضعيفة أو متضاربة؛ لا يوجد دخول شراء أو بيع.");
        } else {
            if(!r.direction.equals(lastSignalDirection)){
                lastSignalDirection=r.direction;
                signalExpiresAt=System.currentTimeMillis()+15L*60L*1000L;
                String originalDetails=r.detail+newsWarning(r.direction)+"\nالدخول الإرشادي: "+fmt(r.entry)+"\nوقف الخسارة: "+fmt(r.stop)
                    +"\nالهدف الأول: "+fmt(r.target1)+"\nالهدف الثاني: "+fmt(r.target2)
                    +"\nالهدف الثالث: "+fmt(r.target3)+"\nالهدف الرابع: "+fmt(r.target4)
                    +"\nالهدف الخامس: "+fmt(r.target5)+"\nالهدف السادس: "+fmt(r.target6)
                    +"\nوقت الإصدار: "+localTime(latestQuoteTime);
                signalPrefs.edit().putString("last_direction",lastSignalDirection).putLong("expires_at",signalExpiresAt)
                    .putString("active_direction",r.direction).putString("active_entry",Double.toString(r.entry))
                    .putString("active_stop",Double.toString(r.stop)).putString("active_target1",Double.toString(r.target1))
                    .putString("active_target2",Double.toString(r.target2)).putString("active_target3",Double.toString(r.target3))
                    .putString("active_target4",Double.toString(r.target4)).putString("active_target5",Double.toString(r.target5))
                    .putString("active_target6",Double.toString(r.target6)).putString("active_details",originalDetails)
                    .putLong("active_issued_at",latestQuoteTime*1000L).putString("last_terminal_status","ACTIVE").apply();
                recordSignalOutcome(r.direction,r.entry,r.stop,r.target1,fingerprint);
                saveSignalHistory(r); postSignalNotification(r);
            }
            if(System.currentTimeMillis()>=signalExpiresAt){
                signalView.setText("التوصية الحالية: WAIT • انتهت صلاحية الإشارة");
                signalDetails.setText("انتهت صلاحية إشارة "+r.direction+"؛ لا تستخدم مستوياتها كصفقة حالية. ننتظر إشارة جديدة.");
                if(signalExpiryView!=null) signalExpiryView.setText("انتهت صلاحية التوصية بعد 15 دقيقة");
            } else {
                signalView.setText((r.direction.equals("BUY")?"شراء":"بيع")+" • توافق فني "+Math.round(r.confidence*100)+"/100");
                signalView.setTextColor(r.direction.equals("BUY")?0xFF16803C:0xFFCF3030);
                signalDetails.setText(r.detail+newsWarning(r.direction)+"\nالدخول الإرشادي: "+fmt(r.entry)+"\nوقف الخسارة: "+fmt(r.stop)
                    +"\nالهدف الأول: "+fmt(r.target1)+"\nالهدف الثاني: "+fmt(r.target2)
                    +"\nالهدف الثالث: "+fmt(r.target3)+"\nالهدف الرابع: "+fmt(r.target4)
                    +"\nالهدف الخامس: "+fmt(r.target5)+"\nالهدف السادس: "+fmt(r.target6)
                    +"\nوقت الإصدار: "+localTime(latestQuoteTime)
                    +"\nتنبيه: مستويات إرشادية من Biquote وليست أسعار تنفيذ لدى XM.");
                uiHandler.removeCallbacks(countdownTask); uiHandler.post(countdownTask);
            }
        }
        if(analystView!=null) analystView.setText(r.diagnostics+"\n"+r.detail+"\nمجلس خوارزمي يضم 10 مجالات تحليل و100 إعداد تصويتي مشتق من قواعد فنية واضحة، ويفحص حتى 400 شمعة عبر M1/M5/M15/M30/H1/H4/D1. هذه ليست 100 خدمة ذكاء اصطناعي مستقلة؛ ويستخدم توافق الأطر والمجالات كقرائن إضافية ولا يشترط تطابقها جميعاً. Biquote مصدر استرشادي وليس حساب XM.");
        if(historyView!=null) historyView.setText(loadSignalHistory());
        syncHomeSignal();
    }

    private String newsWarning(String direction){
        if(latestNews==null)return "\nالأخبار: بانتظار تحديث المصادر؛ لم تُستخدم لتأكيد هذه الإشارة.";
        boolean conflict=(direction.equals("BUY")&&latestNews.bias<0)||(direction.equals("SELL")&&latestNews.bias>0);
        return conflict?"\nتحذير: الميل الإخباري المتاح يعاكس اتجاه الإشارة؛ تحقق من الخبر الأصلي قبل أي قرار.":"\n"+latestNews.confirmation();
    }


    private void testPhoneNotifications(){
        createNotificationChannel();
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},2108);
            return;
        }
        NotificationManager manager=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        if(manager==null)return;
        if(!manager.areNotificationsEnabled() || (Build.VERSION.SDK_INT>=26 &&
                manager.getNotificationChannel(NOTIFICATION_CHANNEL)!=null &&
                manager.getNotificationChannel(NOTIFICATION_CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE)){
            Intent settings=new Intent("android.settings.APP_NOTIFICATION_SETTINGS");
            settings.putExtra("android.provider.extra.APP_PACKAGE",getPackageName());
            startActivity(settings);
            return;
        }
        Notification.Builder builder=Build.VERSION.SDK_INT>=26
                ?new Notification.Builder(this,NOTIFICATION_CHANNEL):new Notification.Builder(this);
        builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("GOLD AI NUCLEAR • اختبار الإشعارات")
                .setContentText("الإشعارات تعمل على هذا الهاتف.")
                .setAutoCancel(true);
        if(Build.VERSION.SDK_INT<26)builder.setPriority(Notification.PRIORITY_HIGH);
        manager.notify(2108,builder.build());
    }

    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grantResults){
        super.onRequestPermissionsResult(requestCode,permissions,grantResults);
        if(requestCode==2108){
            if(grantResults.length>0 && grantResults[0]==PackageManager.PERMISSION_GRANTED){
                testPhoneNotifications();
            }else{
                android.widget.Toast.makeText(this,"إذن الإشعارات مرفوض. فعّله من إعدادات التطبيق.",android.widget.Toast.LENGTH_LONG).show();
            }
        }
    }

    private void createNotificationChannel(){
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel channel=new NotificationChannel(NOTIFICATION_CHANNEL,"تنبيهات توصيات الذهب",NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("تنبيهات صوتية ومرئية لإشارات الذهب والأهداف ووقف الخسارة وانتهاء الصلاحية.");
            channel.enableVibration(true);
            channel.setVibrationPattern(new long[]{0,350,180,350});
            channel.enableLights(true);
            NotificationManager manager=getSystemService(NotificationManager.class);
            if(manager!=null) manager.createNotificationChannel(channel);
        }
    }
    private void postSignalNotification(SampledSignalEngine.Result r){
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        NotificationManager manager=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        if(manager==null)return;
        Intent intent=new Intent(this,MainActivity.class);
        PendingIntent pending=PendingIntent.getActivity(this,0,intent,PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0));
        Notification.Builder builder=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,NOTIFICATION_CHANNEL):new Notification.Builder(this);
        builder.setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("GOLD AI NUCLEAR • "+r.direction)
            .setContentText("دخول "+fmt(r.entry)+" • وقف "+fmt(r.stop)+" • صلاحية 15 دقيقة")
            .setStyle(new Notification.BigTextStyle().bigText(r.detail+" • دخول "+fmt(r.entry)+" • وقف "+fmt(r.stop)+" • TP1–TP6: "+fmt(r.target1)+" / "+fmt(r.target2)+" / "+fmt(r.target3)+" / "+fmt(r.target4)+" / "+fmt(r.target5)+" / "+fmt(r.target6)))
            .setContentIntent(pending).setAutoCancel(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setDefaults(Notification.DEFAULT_ALL)
            .setOnlyAlertOnce(false)
            .setShowWhen(true);
        if(Build.VERSION.SDK_INT<26)builder.setPriority(Notification.PRIORITY_MAX);
        manager.notify(2107,builder.build());
    }
    private String chartFingerprint(){
        // Match recurring candle structure, not candle timestamps or absolute gold price.
        // Each candle is represented by normalized body and wick proportions.
        StringBuilder key=new StringBuilder();
        for(String tf:new String[]{"M1","M5","M15"}){
            java.util.List<XausSpotFeed.Candle> bars=feed.getCandles(tf);
            int end=Math.max(0,bars.size()-1); // exclude the forming candle
            int start=Math.max(0,end-3);
            if(end-start<3)return "INSUFFICIENT";
            key.append(tf).append(':');
            for(int i=start;i<end;i++){
                XausSpotFeed.Candle c=bars.get(i);
                double range=c.high-c.low;
                if(!Double.isFinite(range)||range<=0)return "INSUFFICIENT";
                double body=(c.close-c.open)/range;
                double upper=(c.high-Math.max(c.open,c.close))/range;
                double lower=(Math.min(c.open,c.close)-c.low)/range;
                key.append(Math.round(body*5)).append(',')
                   .append(Math.round(upper*5)).append(',')
                   .append(Math.round(lower*5)).append(';');
            }
        }
        return Integer.toHexString(key.toString().hashCode())+":"+key.length();
    }

    private double savedSignalDouble(String key,double fallback){
        try{return Double.parseDouble(signalPrefs.getString(key,Double.toString(fallback)));}
        catch(Exception ignored){return fallback;}
    }

    private JSONArray loadOutcomeJournal(){
        try{return new JSONArray(signalPrefs.getString("outcome_journal","[]"));}
        catch(Exception ignored){return new JSONArray();}
    }
    private int[] completedTradeOutcomes(){
        int wins=0,losses=0;
        JSONArray journal=loadOutcomeJournal();
        for(int i=0;i<journal.length();i++){
            JSONObject item=journal.optJSONObject(i);
            if(item==null || !TradeWinProbabilityGate.STRATEGY_KEY.equals(item.optString("strategy_key")))continue;
            String status=item.optString("status");
            if("SUCCESS".equals(status))wins++;
            else if("FAILED".equals(status))losses++;
        }
        return new int[]{wins,losses};
    }

    private void saveOutcomeJournal(JSONArray journal){
        signalPrefs.edit().putString("outcome_journal",journal.toString()).apply();
    }
    private void evaluateSignalOutcomes(){
        JSONArray journal=loadOutcomeJournal();
        long now=System.currentTimeMillis();
        java.util.List<XausSpotFeed.Candle> m1=feed.getCandles("M1");
        int end=Math.max(0,m1.size()-1); // exclude the currently forming candle
        boolean changed=false;
        for(int i=0;i<journal.length();i++){
            JSONObject item=journal.optJSONObject(i);
            if(item==null||!"PENDING".equals(item.optString("status")))continue;
            String dir=item.optString("direction");
            double stop=item.optDouble("stop",Double.NaN), target=item.optDouble("target1",Double.NaN);
            long createdQuote=item.optLong("created_quote_ts",0L);
            String outcome=null;
            for(int j=0;j<end;j++){
                XausSpotFeed.Candle candle=m1.get(j);
                if(candle.timestamp<=createdQuote)continue;
                boolean hitTarget="BUY".equals(dir)?candle.high>=target:candle.low<=target;
                boolean hitStop="BUY".equals(dir)?candle.low<=stop:candle.high>=stop;
                if(hitTarget&&hitStop){outcome="AMBIGUOUS";break;}
                if(hitTarget){outcome="SUCCESS";break;}
                if(hitStop){outcome="FAILED";break;}
            }
            if(outcome==null && now-item.optLong("created",now)>=15L*60L*1000L)outcome="EXPIRED";
            if(outcome!=null){
                try{item.put("status",outcome);item.put("resolved",now);changed=true;}catch(Exception ignored){}
            }
        }
        if(changed)saveOutcomeJournal(journal);
    }
    private boolean hasResolvedFingerprint(String fingerprint){
        if(fingerprint==null||fingerprint.equals("INSUFFICIENT"))return false;
        JSONArray journal=loadOutcomeJournal();
        for(int i=0;i<journal.length();i++){
            JSONObject item=journal.optJSONObject(i);
            if(item==null)continue;
            String status=item.optString("status");
            if(fingerprint.equals(item.optString("fingerprint")) &&
                ("SUCCESS".equals(status)||"FAILED".equals(status)||"EXPIRED".equals(status)||"AMBIGUOUS".equals(status)))return true;
        }
        return false;
    }
    private boolean hasPendingStrategyOutcome(){
        JSONArray journal=loadOutcomeJournal();
        for(int i=0;i<journal.length();i++){
            JSONObject item=journal.optJSONObject(i);
            if(item!=null && TradeWinProbabilityGate.STRATEGY_KEY.equals(item.optString("strategy_key")) &&
               "PENDING".equals(item.optString("status")))return true;
        }
        return false;
    }

    private boolean hasRecordedFingerprint(String fingerprint){
        if(fingerprint==null||fingerprint.equals("INSUFFICIENT"))return false;
        JSONArray journal=loadOutcomeJournal();
        for(int i=0;i<journal.length();i++){
            JSONObject item=journal.optJSONObject(i);
            if(item==null)continue;
            String status=item.optString("status");
            if(fingerprint.equals(item.optString("fingerprint")) &&
                ("PENDING".equals(status)||"SUCCESS".equals(status)||"FAILED".equals(status)||"EXPIRED".equals(status)||"AMBIGUOUS".equals(status)))return true;
        }
        return false;
    }

    private void recordSignalOutcome(String direction,double entry,double stop,double target1,String fingerprint){
        if(fingerprint==null||fingerprint.equals("INSUFFICIENT"))return;
        JSONArray journal=loadOutcomeJournal();
        try{
            // Promote an existing shadow candidate to a freshly issued signal so its
            // measured outcome starts at the actual issue quote, not an earlier scan.
            for(int i=0;i<journal.length();i++){
                JSONObject existing=journal.optJSONObject(i);
                if(existing==null||!fingerprint.equals(existing.optString("fingerprint"))||
                   !TradeWinProbabilityGate.STRATEGY_KEY.equals(existing.optString("strategy_key")))continue;
                if(!"PENDING".equals(existing.optString("status")))return;
                existing.put("direction",direction);existing.put("entry",entry);
                existing.put("stop",stop);existing.put("target1",target1);
                existing.put("created",System.currentTimeMillis());
                existing.put("created_quote_ts",latestQuoteTime);
                saveOutcomeJournal(journal);
                return;
            }
            JSONObject item=new JSONObject();
            item.put("fingerprint",fingerprint);item.put("direction",direction);
            item.put("strategy_key",TradeWinProbabilityGate.STRATEGY_KEY);
            item.put("entry",entry);item.put("stop",stop);item.put("target1",target1);
            item.put("created",System.currentTimeMillis());item.put("created_quote_ts",latestQuoteTime);item.put("status","PENDING");
            journal.put(item);
            JSONArray kept=new JSONArray();
            for(int i=Math.max(0,journal.length()-100);i<journal.length();i++)kept.put(journal.getJSONObject(i));
            saveOutcomeJournal(kept);
        }catch(Exception ignored){}
    }

    private void saveSignalHistory(SampledSignalEngine.Result r){
        android.content.SharedPreferences prefs=getSharedPreferences("gold_signal_history",MODE_PRIVATE);
        String old=prefs.getString("items","");
        String entry=localTime(latestQuoteTime)+" | "+r.direction+" | دخول "+fmt(r.entry)+" | وقف "+fmt(r.stop)+" | أهداف "+fmt(r.target1)+"/"+fmt(r.target2);
        String updated=entry+(old.isEmpty()?"":"\n"+old);
        String[] lines=updated.split("\n"); StringBuilder kept=new StringBuilder();
        for(int i=0;i<Math.min(20,lines.length);i++){if(i>0)kept.append('\n');kept.append(lines[i]);}
        prefs.edit().putString("items",kept.toString()).apply();
    }
    private String loadSignalHistory(){
        JSONArray journal=loadOutcomeJournal();
        if(journal.length()==0)return "لا يوجد سجل إشارات محفوظ بعد.";
        StringBuilder out=new StringBuilder("سجل نتائج الإشارات (تقييم آلي عند لمس الهدف الأول أو وقف الخسارة؛ ليس صفقات منفذة):");
        for(int i=journal.length()-1;i>=0;i--){
            JSONObject item=journal.optJSONObject(i);if(item==null)continue;
            String status=item.optString("status","PENDING");
            String label="SUCCESS".equals(status)?"ناجحة • تحقق الهدف الأول":
                "FAILED".equals(status)?"خاطئة • تحقق وقف الخسارة":
                "EXPIRED".equals(status)?"انتهت دون حسم":
                "AMBIGUOUS".equals(status)?"ملتبسة • لامس الهدف والوقف ضمن شمعة واحدة":"قيد المتابعة";
            out.append("\n").append(item.optString("direction")).append(" • ").append(label)
               .append(" • دخول ").append(fmt(item.optDouble("entry",0)));
        }
        return out.toString();
    }

    private String fmt(double v){return String.format(Locale.US,"%.2f",v);}
    private String marketSession(long seconds){
        Calendar cal=Calendar.getInstance(brokerTimeZone(seconds),Locale.US);
        cal.setTimeInMillis(seconds*1000L);
        int day=cal.get(Calendar.DAY_OF_WEEK), minute=cal.get(Calendar.HOUR_OF_DAY)*60+cal.get(Calendar.MINUTE);
        if(day==Calendar.SATURDAY || day==Calendar.SUNDAY) return "السوق مغلق حسب جدول XAUUSD";
        int open=(day==Calendar.MONDAY?61:60), close=23*60+58;
        if(minute<open || minute>=close) return "السوق مغلق / استراحة يومية حسب جدول XAUUSD";
        return "جلسة التداول مفتوحة حسب جدول XAUUSD";
    }

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        GoldMonitoringScheduler.ensureScheduled(this);
        getWindow().setStatusBarColor(0xFF101C2B);getWindow().setNavigationBarColor(0xFF101C2B);
        signalPrefs=getSharedPreferences("gold_signal_history",MODE_PRIVATE);
        lastSignalDirection=signalPrefs.getString("last_direction","WAIT");
        signalExpiresAt=signalPrefs.getLong("expires_at",0L);
        feed=new XausSpotFeed(this);
        LinearLayout app=new LinearLayout(this);app.setOrientation(LinearLayout.VERTICAL);
        app.setBackgroundColor(0xFF0B1422);app.setPadding(dp(10),dp(6),dp(10),dp(8));
        app.addView(text("GOLD AI NUCLEAR",23,true));
        app.addView(text("تحليل الذهب الفوري XAUUSD • Biquote استرشادي وليس اتصال XM/MT5",14,true));
        LinearLayout tabs=new LinearLayout(this);tabs.setOrientation(LinearLayout.HORIZONTAL);
        Button chartTab=new Button(this);chartTab.setText("الشارت");chartTab.setAllCaps(false);
        Button signalsTab=new Button(this);signalsTab.setText("شاشة التوصيات");signalsTab.setAllCaps(false);
        Button calculatorTab=new Button(this);calculatorTab.setText("الحاسبة الذكية");calculatorTab.setAllCaps(false);
        tabs.addView(chartTab,new LinearLayout.LayoutParams(0,dp(48),1f));
        tabs.addView(signalsTab,new LinearLayout.LayoutParams(0,dp(48),1f));
        tabs.addView(calculatorTab,new LinearLayout.LayoutParams(0,dp(48),1f));app.addView(tabs);

        ScrollView chartScroll=new ScrollView(this);
        chartScroll.setFillViewport(true);
        chartScroll.setVerticalScrollBarEnabled(true);
        LinearLayout chartScreen=new LinearLayout(this);chartScreen.setOrientation(LinearLayout.VERTICAL);chartScreen.setBackgroundColor(0xFF0B1422);
        chartScreen.setPadding(0,dp(4),0,dp(12));
        priceView=text("XAU/USD: بانتظار أول سعر موثوق…",22,true);priceView.setTextColor(0xFFFFD166);chartScreen.addView(priceView);
        feedStatus=text("الاتصال بمصدر السعر المجاني…",12,false);chartScreen.addView(feedStatus);
        LinearLayout row1=new LinearLayout(this);row1.setOrientation(LinearLayout.HORIZONTAL);
        addTimeframe(row1,"M1","M1");addTimeframe(row1,"M5","M5");addTimeframe(row1,"M15","M15");addTimeframe(row1,"M30","M30");
        chartScreen.addView(row1);
        LinearLayout row2=new LinearLayout(this);row2.setOrientation(LinearLayout.HORIZONTAL);
        addTimeframe(row2,"H1","H1");addTimeframe(row2,"H4","H4");addTimeframe(row2,"D1","D1");chartScreen.addView(row2);
        chart=new CandlestickChartView(this);
        chart.setMinimumHeight(dp(320));
        chart.setContentDescription("مخطط شموع الذهب XAUUSD");
        chart.setBackgroundColor(0xFF0F1B2D);
        chartScreen.addView(chart,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(350)));
        LinearLayout quickSignalCard=new LinearLayout(this);quickSignalCard.setOrientation(LinearLayout.VERTICAL);
        quickSignalCard.setPadding(dp(8),dp(6),dp(8),dp(6));quickSignalCard.setBackgroundColor(0xFF17263A);
        LinearLayout.LayoutParams quickSignalParams=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        quickSignalParams.setMargins(0,dp(6),0,dp(6));quickSignalCard.setLayoutParams(quickSignalParams);
        homeSignalExpiry=text("الصلاحية: لا توجد توصية نشطة",12,false);quickSignalCard.addView(homeSignalExpiry);
        homeSignalView=text("التوصية الحالية: انتظار البيانات",18,true);homeSignalView.setTextColor(0xFF64748B);quickSignalCard.addView(homeSignalView);
        homeSignalDetails=text("ننتظر اكتمال السعر والشموع وتوافق الأطر الزمنية.",12,false);
        homeSignalDetails.setMaxLines(3);homeSignalDetails.setEllipsize(android.text.TextUtils.TruncateAt.END);quickSignalCard.addView(homeSignalDetails);
        chartScreen.addView(quickSignalCard);
        LinearLayout zoomControls=new LinearLayout(this);zoomControls.setOrientation(LinearLayout.HORIZONTAL);
        Button zoomIn=new Button(this);zoomIn.setText("تكبير +");zoomIn.setAllCaps(false);zoomIn.setTextColor(0xFF101820);zoomIn.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFFFD166));
        Button zoomOut=new Button(this);zoomOut.setText("تصغير −");zoomOut.setAllCaps(false);zoomOut.setTextColor(0xFF101820);zoomOut.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFFFD166));
        Button zoomReset=new Button(this);zoomReset.setText("الحجم الطبيعي");zoomReset.setAllCaps(false);zoomReset.setTextColor(0xFFEAF2FC);zoomReset.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF33465E));
        zoomControls.addView(zoomIn,new LinearLayout.LayoutParams(0,dp(46),1f));zoomControls.addView(zoomOut,new LinearLayout.LayoutParams(0,dp(46),1f));zoomControls.addView(zoomReset,new LinearLayout.LayoutParams(0,dp(46),1f));
        zoomIn.setOnClickListener(v->chart.zoomIn());zoomOut.setOnClickListener(v->chart.zoomOut());zoomReset.setOnClickListener(v->chart.resetZoom());
        chartScreen.addView(zoomControls);
        section(chartScreen,"مواعيد التداول والتوقيت","وقت إصدار الإشارة معروض بتوقيت تركيا المحلي (Europe/Istanbul)، وليس كتوقيت خادم الوسيط. مواعيد الجلسات تقديرية وقد تختلف مع العطلات والتوقيت الصيفي.");
        section(chartScreen,"رادار السيولة • العد التنازلي اليومي","مواعيد آسيا ولندن ونيويورك، مع حساب الوقت المتبقي تلقائياً طوال الأسبوع.");
        liquidityRadarView=text("جارٍ حساب نوافذ الجلسات القادمة…",13,false);chartScreen.addView(liquidityRadarView);
        chartScroll.addView(chartScreen);

        ScrollView signalsScroll=new ScrollView(this);
        LinearLayout signalsScreen=new LinearLayout(this);signalsScreen.setOrientation(LinearLayout.VERTICAL);signalsScreen.setBackgroundColor(0xFF0B1422);
        signalsScreen.setPadding(0,dp(4),0,dp(12));
        signalExpiryView=text("الصلاحية: لا توجد توصية نشطة",13,false);signalsScreen.addView(signalExpiryView);
        signalView=text("التوصية الحالية: انتظار البيانات",20,true);
        signalView.setTextColor(0xFF64748B);
        signalsScreen.addView(signalView);
        signalDetails=text("نجمع عينات السعر. لا نعرض توصية قبل اكتمال بيانات كافية.",13,false);signalsScreen.addView(signalDetails);
        section(signalsScreen,"شروط التوصية","يشترط توفر 35 شمعة OHLC مكتملة ومتتالية بلا فجوات في إطارين صالحين على الأقل من M1 وM5 وM15، واتفاقهما اتجاهياً. يراجع المجلس الأطر السبعة والمجالات المتخصصة كأدلة سياقية. لا تتحول الفرصة الفنية إلى BUY/SELL إلا بعد توفر 50 نتيجة تاريخية محسومة للاستراتيجية نفسها واجتياز الحد السفلي Wilson عند 95% نسبة 80%. قبل ذلك تبقى WAIT مع تسجيل المرشحات للتقييم. قوة التوافق الفني ليست احتمال ربح. السعر الحي شرط أساسي.");
        analystView=text("حالة التحليل: محرك فني متعدد الأطر قيد جمع البيانات. لا توجد 20 خدمة محلل مستقلة متصلة حالياً.",13,false);\n        signalsScreen.addView(analystView);
        section(signalsScreen,"خبير الشموع اليابانية • تحليل البورصة","تحليل تعليمي وفني للشموع المكتملة في سوق الذهب XAUUSD، وليس للخيارات الثنائية. يعرض OHLC والجسم والظلال والنسب والنماذج والسياق عبر الأطر السبعة. لا يصدر صفقة مستقلة ولا ينفذ أوامر.");
        candleExpertView=text("بانتظار بيانات OHLC المكتملة لتحليل الشموع عبر الأطر الزمنية…",13,false);
        candleExpertView.setTextIsSelectable(true);
        signalsScreen.addView(candleExpertView);
        section(signalsScreen,"خطط الأوامر المعلقة • معايرة مستقلة","تُعاد معايرة BUY LIMIT وSELL LIMIT وBUY STOP وSELL STOP كلٌ على حدة من شموع M15 التاريخية. لا تُعرض خطة إلا بعد 50 نتيجة محسومة على الأقل واجتياز Wilson 95% عند 80%. تُحفظ مستويات التفعيل وSL وTP1–TP6 والحالة محلياً، والخطط تحليلية فقط ولا تُرسل إلى XM/MT5.");
        pendingCalibrationView=text("بانتظار شموع M15 مكتملة لإعادة التشغيل التاريخية…",12,false);
        signalsScreen.addView(pendingCalibrationView);
        newsView=text("جارٍ جلب عناوين الأخبار الاقتصادية المجانية…",13,false);
        section(signalsScreen,"تأكيد الأخبار الاقتصادية","عناوين RSS من Kitco وFederal Reserve وBLS. تحليل الميل بالكلمات مفتاحي وتقريبي، وليس قراءة خبرية عميقة أو توصية مستقلة.");
        signalsScreen.addView(newsView);
        Button refresh=new Button(this);refresh.setText("تحديث الصفقات");refresh.setAllCaps(false);refresh.setTextColor(0xFF07130D);
        refresh.setTextSize(16);refresh.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        refresh.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF35C477));
        refresh.setOnClickListener(v->{tradeRefreshStatus.setText("جارٍ طلب تحديث السعر والشموع من المصدر…");feed.refreshNow();});
        signalsScreen.addView(refresh,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(50)));
        Button testNotifications=new Button(this);
        testNotifications.setText("اختبار إشعارات الهاتف");
        testNotifications.setAllCaps(false);
        testNotifications.setOnClickListener(v->testPhoneNotifications());
        signalsScreen.addView(testNotifications,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(48)));
        historyView=text(loadSignalHistory(),12,false);signalsScreen.addView(historyView);
        tradeRefreshStatus=text("لا توجد توصيات نشطة بعد.",12,false);signalsScreen.addView(tradeRefreshStatus);
        signalsScroll.addView(signalsScreen);

        ScrollView calculatorScroll=new ScrollView(this);
        LinearLayout calculatorScreen=new LinearLayout(this);calculatorScreen.setOrientation(LinearLayout.VERTICAL);
        calculatorScreen.setBackgroundColor(0xFF0B1422);calculatorScreen.setPadding(0,dp(8),0,dp(12));
        calculatorScreen.addView(text("الحاسبة الإلكترونية الذكية",20,true));
        calculatorScreen.addView(text("تحليل تلقائي للمؤشرات والسعر والاتجاه، ثم حساب الدخول والوقف وستة أهداف. لا تحتاج إلى إدخال مستويات الصفقة يدوياً.",13,false));
        smartCalculatorView=text("بانتظار بيانات السوق الحية والشموع المكتملة لتحليل المؤشرات وحساب الخطة تلقائياً…",13,false);
        smartCalculatorView.setPadding(dp(12),dp(12),dp(12),dp(12));
        smartCalculatorView.setBackgroundColor(0xFF17263A);
        calculatorScreen.addView(smartCalculatorView);
        calculatorScreen.addView(text("حاسبة المخاطرة النقدية (اختيارية)",16,true));
        calculatorScreen.addView(text("يمكنك استخدام الحقول التالية لسيناريو يدوي. حساب حجم العقد والأرباح النقدية يتطلب مواصفات XM المؤكدة.",12,false));
        android.widget.EditText calcEquity=calcInput("رصيد / حقوق الحساب بعملة الحساب (مثال 1000)");
        android.widget.EditText calcRisk=calcInput("نسبة المخاطرة % (مثال 1)");
        android.widget.EditText calcEntry=calcInput("سعر الدخول");
        android.widget.EditText calcStop=calcInput("وقف الخسارة");
        android.widget.EditText calcTp1=calcInput("الهدف الأول");
        android.widget.EditText calcTp2=calcInput("الهدف الثاني");
        android.widget.EditText calcTp3=calcInput("الهدف الثالث");
        android.widget.EditText calcTp4=calcInput("الهدف الرابع");
        android.widget.EditText calcTp5=calcInput("الهدف الخامس");
        android.widget.EditText calcTp6=calcInput("الهدف السادس");
        android.widget.EditText calcSpread=calcInput("السبريد السعري (اختياري، 0 إذا غير معروف)");
        android.widget.RadioGroup calcSide=new android.widget.RadioGroup(this);calcSide.setOrientation(android.widget.RadioGroup.HORIZONTAL);
        android.widget.RadioButton calcBuy=new android.widget.RadioButton(this);calcBuy.setText("شراء BUY");calcBuy.setTextColor(0xFFE5EDF7);calcBuy.setId(android.view.View.generateViewId());calcBuy.setChecked(true);
        android.widget.RadioButton calcSell=new android.widget.RadioButton(this);calcSell.setText("بيع SELL");calcSell.setTextColor(0xFFE5EDF7);calcSell.setId(android.view.View.generateViewId());
        calcSide.addView(calcBuy);calcSide.addView(calcSell);calculatorScreen.addView(calcSide);
        calculatorScreen.addView(calcEquity);calculatorScreen.addView(calcRisk);calculatorScreen.addView(calcEntry);
        calculatorScreen.addView(calcStop);calculatorScreen.addView(calcTp1);calculatorScreen.addView(calcTp2);
        calculatorScreen.addView(calcTp3);calculatorScreen.addView(calcTp4);calculatorScreen.addView(calcTp5);calculatorScreen.addView(calcTp6);calculatorScreen.addView(calcSpread);
        TextView calcResult=text("الحاسبة جاهزة. أدخل بياناتك ثم اضغط احسب الخطة.",14,false);calculatorScreen.addView(calcResult);
        Button calcButton=new Button(this);calcButton.setText("احسب خطة الصفقة تلقائياً");calcButton.setAllCaps(false);
        calcButton.setOnClickListener(v->{
            try {
                double eq=Double.parseDouble(calcEquity.getText().toString().trim());
                double risk=Double.parseDouble(calcRisk.getText().toString().trim());
                double entry=Double.parseDouble(calcEntry.getText().toString().trim());
                double stop=Double.parseDouble(calcStop.getText().toString().trim());
                double t1=Double.parseDouble(calcTp1.getText().toString().trim());
                double t2=Double.parseDouble(calcTp2.getText().toString().trim());
                double t3=Double.parseDouble(calcTp3.getText().toString().trim());
                double t4=Double.parseDouble(calcTp4.getText().toString().trim());
                double t5=Double.parseDouble(calcTp5.getText().toString().trim());
                double t6=Double.parseDouble(calcTp6.getText().toString().trim());
                String sp=calcSpread.getText().toString().trim();double spread=sp.isEmpty()?0:Double.parseDouble(sp);
                AutomaticTradeCalculator.Input input=new AutomaticTradeCalculator.Input(
                    calcBuy.isChecked(),eq,risk,entry,stop,t1,t2,t3,t4,t5,t6,spread,Double.NaN,null);
                AutomaticTradeCalculator.Result result=AutomaticTradeCalculator.calculate(input);
                calcResult.setText(result.available
                    ? "مخاطرة الوقف: "+fmt(result.stopLossCash)+" • المخاطرة مع السبريد: "+fmt(result.totalRiskCash)+" • العقد: "+result.lots
                      +"\\nTP1: "+fmt(result.target1Profit)+" | TP2: "+fmt(result.target2Profit)
                      +" | TP3: "+fmt(result.target3Profit)+" | TP4: "+fmt(result.target4Profit)
                      +" | TP5: "+fmt(result.target5Profit)+" | TP6: "+fmt(result.target6Profit)
                      +"\\nR:R "+String.format(Locale.US,"%.2f / %.2f / %.2f / %.2f / %.2f / %.2f",result.rewardRisk1,result.rewardRisk2,result.rewardRisk3,result.rewardRisk4,result.rewardRisk5,result.rewardRisk6)
                      +"\\nالسبريد: "+fmt(result.spreadCost)+" • الهامش التقديري: "+fmt(result.estimatedMargin)
                    : "الحساب غير مكتمل: "+result.reason
                      +"\\nلم يتم ربط مواصفات عقد XAUUSD من XM وقيمة التحويل المؤكدة بعد. لا نستخدم قيماً افتراضية حتى لا نعطي حجم عقد أو مخاطرة مضللة.");
            } catch(Exception ex) { calcResult.setText("تحقق من إدخال جميع الأرقام بصيغة صحيحة."); }
        });
        calculatorScreen.addView(calcButton,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(52)));
        calculatorScreen.addView(text("حماية الدقة: لا نفترض حجم العقد أو قيمة التيك أو الرافعة أو الهامش أو الحد الأدنى للعقد لدى XM. هذه الحاسبة لا تنفذ أوامر تداول.",12,false));
        calculatorScroll.addView(calculatorScreen);
        chartTab.setOnClickListener(v->{chartScroll.setVisibility(ScrollView.VISIBLE);signalsScroll.setVisibility(ScrollView.GONE);calculatorScroll.setVisibility(ScrollView.GONE);});
        signalsTab.setOnClickListener(v->{chartScroll.setVisibility(ScrollView.GONE);signalsScroll.setVisibility(ScrollView.VISIBLE);calculatorScroll.setVisibility(ScrollView.GONE);signalsScroll.scrollTo(0,0);});
        calculatorTab.setOnClickListener(v->{chartScroll.setVisibility(ScrollView.GONE);signalsScroll.setVisibility(ScrollView.GONE);calculatorScroll.setVisibility(ScrollView.VISIBLE);calculatorScroll.scrollTo(0,0);});
        app.addView(chartScroll,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f));
        app.addView(signalsScroll,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f));
        signalsScroll.setVisibility(ScrollView.GONE);setContentView(app);

        createNotificationChannel();
        uiHandler.post(newsRefreshTask);
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},2107);
        uiHandler.post(liquidityRadarTask);
        feed.start(selectedTimeframe,(snapshot,error)->{
            if(snapshot==null || !snapshot.quoteFresh){
                hasLiveQuote=false;latestBid=Double.NaN;latestAsk=Double.NaN;latestSpread=Double.NaN;
                String why=snapshot!=null && snapshot.quoteError!=null?snapshot.quoteError:error;
                String candleState=snapshot!=null?snapshot.candleStatus:"لم تصل بيانات الشموع بعد";
                feedStatus.setText("لا يوجد سعر حي مؤكد: "+(why==null?"تعذر الاتصال":why)
                    +" • "+candleState+" • نعرض الشموع المتاحة دون إصدار دخول.");
                priceView.setText("XAU/USD: السعر الحي غير متاح");
                // Keep independently fetched OHLC visible and report its true count.
                refreshChartFromStore();
                updateSignal();return;
            }
            latestPrice=snapshot.price;latestBid=snapshot.bid;latestAsk=snapshot.ask;
            latestSpread=snapshot.spread;latestQuoteTime=snapshot.timestamp;hasLiveQuote=true;
            priceView.setText("XAU/USD  $"+fmt(latestPrice));
            feedStatus.setText("مصدر Biquote الاسترشادي (ليس XM) • السبريد: "+fmt(snapshot.spread)+" • "+selectedTimeframe+" • عدد الشموع: "+feed.getCandles(selectedTimeframe).size()
                +" • "+snapshot.candleStatus+" • "+marketSession(latestQuoteTime)
                +" • آخر تحديث: "+localTime(latestQuoteTime)+" • REST احتياطي؛ حالة البث تظهر أعلاه");
            refreshChartFromStore();
            long wallNow=System.currentTimeMillis();
            if(wallNow-lastSignalEvaluationWallMs>=5000L){lastSignalEvaluationWallMs=wallNow;updateSignal();}
        });
    }

    @Override protected void onDestroy(){uiHandler.removeCallbacks(countdownTask);uiHandler.removeCallbacks(newsRefreshTask);uiHandler.removeCallbacks(liquidityRadarTask);if(feed!=null)feed.stop();super.onDestroy();}
}
