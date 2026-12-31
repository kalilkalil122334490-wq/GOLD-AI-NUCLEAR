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

    @Test public void radarFlagsRangeExpansionAsPriceActivityNotVolume() {
        java.util.List<XausSpotFeed.Candle> bars=new java.util.ArrayList<>();
        for(int i=0;i<20;i++) bars.add(new XausSpotFeed.Candle(i*60,2000,2001,1999,2000,0,true));
        bars.add(new XausSpotFeed.Candle(20*60,2000,2005,1999,2003,0,true));
        String report=GoldLiquidityRadar.report(1798416000000L,bars);
        assertTrue(report.contains("اندفاع سعري قوي محتمل"));
        assertTrue(report.contains("ليس قياس حجم تداول"));
    }

    @Test public void radarExplainsThatSessionClockIsNotConfirmedLiquidity() {
        String report=GoldLiquidityRadar.report(1798416000000L);
        assertTrue(report.contains("لا يؤكد دخول سيولة فعلية"));
        assertTrue(report.contains("غير مؤكدة"));
    }
}
