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

    @Test public void radarExplainsThatSessionClockIsNotConfirmedLiquidity() {
        String report=GoldLiquidityRadar.report(1798416000000L);
        assertTrue(report.contains("لا يؤكد دخول سيولة فعلية"));
        assertTrue(report.contains("غير مؤكدة"));
    }
}
