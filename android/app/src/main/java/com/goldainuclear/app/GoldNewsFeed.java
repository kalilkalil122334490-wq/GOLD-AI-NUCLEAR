package com.goldainuclear.app;

import android.os.Handler;
import android.os.Looper;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Free RSS headlines; news is a cautious confirmation filter, never a standalone trade signal. */
final class GoldNewsFeed {
    private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final String[][] SOURCES={
        {"Kitco Gold/Commodities","https://www.kitco.com/news/category/commodities/rss"},
        {"Federal Reserve","https://www.federalreserve.gov/feeds/press_all.xml"},
        {"US BLS","https://www.bls.gov/feed/bls_latest.rss"}
    };
    static final class Snapshot {
        final String text; final int bias; final long updated;
        Snapshot(String t,int b,long u){text=t;bias=b;updated=u;}
        String confirmation(){return bias>0?"الأخبار الحديثة تميل لدعم الذهب":bias<0?"الأخبار الحديثة تميل للضغط على الذهب":"لا يوجد تأكيد إخباري واضح؛ لا نستخدم الأخبار وحدها.";}
    }
    interface Callback{void onNews(Snapshot snapshot);}
    static void fetch(Callback callback){
        IO.execute(()->{
            List<String> lines=new ArrayList<>();int score=0;long now=System.currentTimeMillis();
            for(String[] source:SOURCES){
                try{
                    List<Item> items=read(source[1],source[0]);
                    for(Item item:items){
                        lines.add("• "+item.source+": "+item.title);
                        if(now-item.time<=72L*60L*60L*1000L)score+=sentiment(item.title);
                    }
                }catch(Exception e){lines.add("• "+source[0]+": تعذر التحديث حالياً");}
            }
            int bias=score>=2?1:score<=-2?-1:0;
            String body="تأكيد الأخبار (RSS مجاني • آخر 72 ساعة)\n"+(lines.isEmpty()?"لا توجد عناوين متاحة.":join(lines,8))+
                "\n"+(bias>0?"ميل إخباري داعم للذهب":bias<0?"ميل إخباري ضاغط على الذهب":"الأخبار محايدة أو متضاربة")+
                "\nالأخبار عامل تأكيد فقط؛ لا تنشئ دخولاً دون توافق التحليل الفني.";
            Snapshot result=new Snapshot(body,bias,now);
            MAIN.post(()->callback.onNews(result));
        });
    }
    private static final class Item{String source,title;long time;Item(String s,String t,long d){source=s;title=t;time=d;}}
    private static List<Item> read(String address,String source)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();
        c.setConnectTimeout(7000);c.setReadTimeout(7000);c.setRequestProperty("User-Agent","GOLD-AI-NUCLEAR/1.0");
        List<Item> out=new ArrayList<>();
        try(InputStream in=c.getInputStream()){
            XmlPullParser p=XmlPullParserFactory.newInstance().newPullParser();p.setInput(in,"UTF-8");
            boolean inItem=false;String title=null,date=null;int event;
            while((event=p.next())!=XmlPullParser.END_DOCUMENT){
                if(event==XmlPullParser.START_TAG){
                    String tag=p.getName();
                    if("item".equalsIgnoreCase(tag)||"entry".equalsIgnoreCase(tag)){inItem=true;title=null;date=null;}
                    else if(inItem&&"title".equalsIgnoreCase(tag))title=p.nextText();
                    else if(inItem&&("pubDate".equalsIgnoreCase(tag)||"published".equalsIgnoreCase(tag)||"updated".equalsIgnoreCase(tag)))date=p.nextText();
                }else if(event==XmlPullParser.END_TAG&&("item".equalsIgnoreCase(p.getName())||"entry".equalsIgnoreCase(p.getName()))){
                    if(inItem&&title!=null&&!title.trim().isEmpty())out.add(new Item(source,clean(title),parseDate(date)));
                    inItem=false;if(out.size()>=4)break;
                }
            }
        }finally{c.disconnect();}
        return out;
    }
    private static int sentiment(String raw){
        String s=raw.toLowerCase(Locale.US);int v=0;
        String[] positive={"gold rises","gold gains","gold climbs","rate cut","cuts rates","dovish","weaker dollar","dollar falls","yields fall","yields drop","safe haven","geopolitical tensions","war escalates"};
        String[] negative={"gold falls","gold drops","gold slides","rate hike","raises rates","hawkish","stronger dollar","dollar rises","yields rise","yields climb","higher for longer"};
        for(String k:positive)if(s.contains(k))v++;
        for(String k:negative)if(s.contains(k))v--;
        return Math.max(-1,Math.min(1,v));
    }
    private static String clean(String s){return s.replaceAll("<[^>]*>"," ").replace("&amp;","&").replace("&quot;","\"").replace("&#39;","'").replaceAll("\\s+"," ").trim();}
    private static long parseDate(String value){
        if(value==null)return 0;
        String[] patterns={"EEE, dd MMM yyyy HH:mm:ss z","yyyy-MM-dd'T'HH:mm:ss'Z'","yyyy-MM-dd'T'HH:mm:ssXXX"};
        for(String pattern:patterns)try{SimpleDateFormat f=new SimpleDateFormat(pattern,Locale.US);f.setTimeZone(TimeZone.getTimeZone("UTC"));ParsePosition p=new ParsePosition(0);Date d=f.parse(value,p);if(d!=null)return d.getTime();}catch(Exception ignored){}
        return 0;
    }
    private static String join(List<String> x,int max){StringBuilder b=new StringBuilder();for(int i=0;i<Math.min(max,x.size());i++){if(i>0)b.append('\n');b.append(x.get(i));}return b.toString();}
    private GoldNewsFeed(){}
}