package com.goldainuclear.app;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.Calendar;
import java.util.TimeZone;

public class GoldLiquidityRadarTest {
    @Test public void radarShowsIstanbulTimesCountdownAndMajorSessions() {
        Calendar c=Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.clear(); c.set(2026,Calendar.DECEMBER,28,0,0,0);
        String report=GoldLiquidityRadar.report(c.getTimeInMillis());
        assertTrue(report.contains("Europe/Istanbul"));
        assertTrue(report.contains("المتبقي"));
        assertTrue(report.contains("لندن"));
        assertTrue(report.contains("نيويورك"));
        assertTrue(report.contains("طوكيو"));
    }

    @Test public void radarUsesFreshCompletedM1BarsAndExcludesFormingTail() {
        long now=System.currentTimeMillis();
        long currentMinute=(now/60000L)*60L;
        long latestCompleted=currentMinute-60L;
        java.util.List<XausSpotFeed.Candle> bars=new java.util.ArrayList<>();
        for(int i=0;i<20;i++) {
            long ts=latestCompleted-(20-i)*60L;
            bars.add(new XausSpotFeed.Candle(ts,2000,2001,1999,2000,0,true));
        }
        bars.add(new XausSpotFeed.Candle(latestCompleted,2000,2005,1999,2003,0,true));
        // The last bar is still forming and must never drive the activity flag.
        bars.add(new XausSpotFeed.Candle(latestCompleted+60L,2003,2010,1998,2008,1,true));
        String report=GoldLiquidityRadar.report(now,bars);
        assertTrue(report.contains("اندفاع سعري قوي محتمل"));
        assertTrue(report.contains("ليس قياس حجم تداول"));
        assertTrue(report.contains("مؤشر النشاط من M1 المكتملة"));
    }

    @Test public void radarRejectsStaleOrGappedM1ActivityData() {
        long now=System.currentTimeMillis();
        java.util.List<XausSpotFeed.Candle> stale=new java.util.ArrayList<>();
        long old=now/1000L-3600L;
        for(int i=0;i<22;i++) stale.add(new XausSpotFeed.Candle(old+i*60L,2000,2001,1999,2000,0,true));
        assertTrue(GoldLiquidityRadar.report(now,stale).contains("قديمة أو توقيتها غير صالح"));

        java.util.List<XausSpotFeed.Candle> gap=new java.util.ArrayList<>();
        long recent=(now/60000L)*60L-60L;
        for(int i=0;i<22;i++) {
            long ts=recent-(21-i)*60L;
            if(i==10) ts+=60L;
            gap.add(new XausSpotFeed.Candle(ts,2000,2001,1999,2000,0,true));
        }
        assertTrue(GoldLiquidityRadar.report(now,gap).contains("فجوة في شموع M1"));

        // A gap in the earliest interval covered by the 20-bar baseline is rejected.
        java.util.List<XausSpotFeed.Candle> baselineGap=new java.util.ArrayList<>();
        long baselineStart=recent-60L;
        for(int i=0;i<22;i++) {
            long ts=baselineStart-(21-i)*60L;
            if(i==1) ts+=60L;
            baselineGap.add(new XausSpotFeed.Candle(ts,2000,2001,1999,2000,0,true));
        }
        assertTrue(GoldLiquidityRadar.report(now,baselineGap).contains("فجوة في شموع M1"));
    }

    @Test public void radarExplainsThatSessionClockIsNotConfirmedLiquidity() {
        String report=GoldLiquidityRadar.report(1798416000000L);
        assertTrue(report.contains("لا يؤكد دخول سيولة فعلية"));
        assertTrue(report.contains("غير مؤكدة"));
    }
}
