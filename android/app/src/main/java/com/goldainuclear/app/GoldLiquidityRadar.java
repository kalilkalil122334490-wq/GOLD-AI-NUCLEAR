package com.goldainuclear.app;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Session-clock estimates for gold activity. Session times are not proof of actual liquidity. */
final class GoldLiquidityRadar {
    private static final TimeZone ISTANBUL=TimeZone.getTimeZone("Europe/Istanbul");
    private static final String[][] SESSIONS={
        {"طوكيو / آسيا","Asia/Tokyo","09:00","18:00"},
        {"لندن / أوروبا","Europe/London","08:00","17:00"},
        {"نيويورك / أمريكا","America/New_York","08:00","17:00"}
    };
    private GoldLiquidityRadar(){}

    private static Calendar at(long dayMillis,String zone,int hour,int minute){
        // The schedule loop is anchored to the Istanbul calendar day. Preserve that
        // civil date when constructing the local session clock; converting the
        // midnight instant first can shift Tokyo to the following date.
        Calendar istanbulDay=Calendar.getInstance(ISTANBUL,Locale.US);
        istanbulDay.setTimeInMillis(dayMillis);
        Calendar c=Calendar.getInstance(TimeZone.getTimeZone(zone),Locale.US);
        c.clear(); c.set(istanbulDay.get(Calendar.YEAR),istanbulDay.get(Calendar.MONTH),
            istanbulDay.get(Calendar.DAY_OF_MONTH),hour,minute,0);
        c.set(Calendar.MILLISECOND,0); return c;
    }
    private static String clock(long millis){
        SimpleDateFormat f=new SimpleDateFormat("EEE dd/MM HH:mm",new Locale("ar"));
        f.setTimeZone(ISTANBUL); return f.format(new Date(millis))+" بتوقيت تركيا";
    }
    private static String remaining(long ms){
        long sec=Math.max(0,ms/1000L), days=sec/86400L, hours=(sec%86400L)/3600L, mins=(sec%3600L)/60L;
        if(days>0)return days+" يوم "+hours+" ساعة";
        if(hours>0)return hours+" ساعة "+mins+" دقيقة";
        return mins+" دقيقة";
    }

    private static String marketActivity(List<XausSpotFeed.Candle> candles,long now){
        if(candles==null) return "نشاط السعر: بانتظار شموع M1 مكتملة لقياس اتساع النطاق.";
        List<XausSpotFeed.Candle> complete=new ArrayList<>();
        // Candle.fullOhlc describes whether OHLC fields are populated, not whether
        // the minute has closed: REST history can mark the current minute full too.
        // Use the M1 bucket boundary to exclude the forming minute consistently,
        // whether it arrived through REST or as a partial SignalR candle.
        long currentMinute=(now/60000L)*60L;
        for(XausSpotFeed.Candle c:candles)
            if(c!=null&&c.fullOhlc&&c.timestamp<currentMinute) complete.add(c);
        if(complete.size()<21) return "نشاط السعر: نحتاج 21 شمعة M1 مكتملة؛ لا يمكن تقييم الاندفاع بعد.";
        int last=complete.size()-1;
        XausSpotFeed.Candle latestBar=complete.get(last);
        long ageSeconds=now/1000L-latestBar.timestamp;
        if(ageSeconds<0||ageSeconds>180)
            return "نشاط السعر: آخر شمعة M1 مكتملة قديمة أو توقيتها غير صالح؛ المؤشر غير متاح حالياً.";
        for(int i=last-19;i<=last;i++)
            if(complete.get(i).timestamp-complete.get(i-1).timestamp!=60L)
                return "نشاط السعر: توجد فجوة في شموع M1؛ لا نعرض اندفاعاً من بيانات متقطعة.";
        double latest=latestBar.high-latestBar.low, sum=0;
        for(int i=last-20;i<last;i++) sum+=complete.get(i).high-complete.get(i).low;
        double average=sum/20.0;
        if(!Double.isFinite(latest)||!Double.isFinite(average)||average<=0)
            return "نشاط السعر: تعذر التحقق من جودة نطاق شموع M1.";
        double ratio=latest/average;
        String level=ratio>=1.8?"اندفاع سعري قوي محتمل":ratio>=1.3?"اتساع سعري متوسط":"لا يوجد اتساع سعري غير معتاد";
        return "مؤشر النشاط من M1 المكتملة: "+level+" • نطاق آخر شمعة مكتملة/متوسط 20 شمعة: "
            +String.format(Locale.US,"%.2f",ratio)+"x. هذا قياس حركة سعرية وليس قياس حجم تداول أو إثبات دخول السيولة.";
    }

    private static boolean weekday(Calendar c){
        int d=c.get(Calendar.DAY_OF_WEEK); return d!=Calendar.SATURDAY && d!=Calendar.SUNDAY;
    }
    static String report(long now){ return report(now,null); }

    static String report(long now,List<XausSpotFeed.Candle> candles){
        StringBuilder out=new StringBuilder("رادار جلسات الذهب • جميع الأوقات بتوقيت تركيا (Europe/Istanbul)\n");
        long next=Long.MAX_VALUE; String nextName="";
        List<String> schedule=new ArrayList<>();
        Calendar base=Calendar.getInstance(ISTANBUL,Locale.US); base.setTimeInMillis(now);
        for(int offset=0;offset<8;offset++){
            Calendar day=(Calendar)base.clone(); day.add(Calendar.DAY_OF_YEAR,offset);
            if(!weekday(day))continue;
            for(String[] session:SESSIONS){
                String[] hm=session[2].split(":");
                Calendar start=at(day.getTimeInMillis(),session[1],Integer.parseInt(hm[0]),Integer.parseInt(hm[1]));
                long ts=start.getTimeInMillis();
                if(ts>=now && ts<next){next=ts;nextName=session[0];}
                schedule.add(session[0]+": "+clock(ts));
            }
        }
        boolean active=false;
        for(String[] session:SESSIONS){
            Calendar local=Calendar.getInstance(TimeZone.getTimeZone(session[1]),Locale.US);
            local.setTimeInMillis(now);
            int minute=local.get(Calendar.HOUR_OF_DAY)*60+local.get(Calendar.MINUTE);
            String[] a=session[2].split(":"),b=session[3].split(":");
            int open=Integer.parseInt(a[0])*60+Integer.parseInt(a[1]);
            int close=Integer.parseInt(b[0])*60+Integer.parseInt(b[1]);
            if(weekday(local)&&minute>=open&&minute<close)active=true;
        }
        if(active) out.append("الحالة الزمنية: جلسة رئيسية مفتوحة الآن. هذا لا يؤكد دخول سيولة فعلية.\n");
        else out.append("الحالة الزمنية: خارج ساعات الجلسات الرئيسية حالياً.\n");
        out.append(marketActivity(candles,now)).append("\n");
        if(next!=Long.MAX_VALUE) out.append("النافذة الرئيسية القادمة: ").append(nextName).append("\n")
            .append("الموعد: ").append(clock(next)).append("\n")
            .append("المتبقي: ").append(remaining(next-now)).append("\n");
        out.append("\nجدول الجلسات القادمة:").append("\n");
        for(String line:schedule)out.append("• ").append(line).append("\n");
        out.append("\nقوة السيولة: غير مؤكدة من مصدر السعر الحالي؛ لا تتوفر بيانات عمق السوق أو حجم تداول موثوق. ")
            .append("تُستخدم هذه المواعيد لتقدير النشاط المعتاد فقط، وتتغير مع التوقيت الصيفي والعطلات.");
        return out.toString();
    }
}
