package com.goldainuclear.app;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.Arrays;
import java.util.List;

public class JapaneseCandleExpertTest {
    @Test public void detectsHammerAndReportsOhlcRatiosInArabic() {
        long now=2000000000L;
        List<XausSpotFeed.Candle> bars=Arrays.asList(
            new XausSpotFeed.Candle(now-180,100,102,98,99,10,true),
            new XausSpotFeed.Candle(now-120,99,100,96,99.5,10,true),
            new XausSpotFeed.Candle(now-60,99,99.8,94,99.5,10,true));
        String report=JapaneseCandleExpert.analyze(bars,"M1",now);
        assertTrue(report.contains("مطرقة محتملة"));
        assertTrue(report.contains("OHLC"));
        assertTrue(report.contains("الظل السفلي"));
        assertTrue(report.contains("الإبطال"));
    }

    @Test public void detectsBullishEngulfing() {
        long now=2000000000L;
        List<XausSpotFeed.Candle> bars=Arrays.asList(
            new XausSpotFeed.Candle(now-120,105,106,99,100,10,true),
            new XausSpotFeed.Candle(now-60,99,107,98,106,10,true));
        assertTrue(JapaneseCandleExpert.analyze(bars,"M1",now).contains("ابتلاع شرائي"));
    }

    @Test public void ignoresCurrentlyFormingCandle() {
        long now=2000000000L;
        List<XausSpotFeed.Candle> bars=Arrays.asList(
            new XausSpotFeed.Candle(now,99,120,90,119,10,true));
        String report=JapaneseCandleExpert.analyze(bars,"M1",now);
        assertTrue(report.contains("بانتظار إغلاق أول شمعة مكتملة"));
    }

    @Test public void rejectsMalformedOhlc() {
        long now=2000000000L;
        List<XausSpotFeed.Candle> bars=Arrays.asList(
            new XausSpotFeed.Candle(now-60,100,95,98,101,10,true));
        assertTrue(JapaneseCandleExpert.analyze(bars,"M1",now).contains("لا توجد شموع OHLC صالحة"));
    }

    @Test public void identifiesDoji() {
        long now=2000000000L;
        List<XausSpotFeed.Candle> bars=Arrays.asList(
            new XausSpotFeed.Candle(now-60,100,104,96,100.2,10,true));
        assertTrue(JapaneseCandleExpert.analyze(bars,"M1",now).contains("دوجي"));
    }

    @Test public void detectsBullishHarami() {
        long now=2000000000L;
        List<XausSpotFeed.Candle> bars=Arrays.asList(
            new XausSpotFeed.Candle(now-120,110,112,98,100,10,true),
            new XausSpotFeed.Candle(now-60,102,108,101,106,10,true));
        assertTrue(JapaneseCandleExpert.analyze(bars,"M1",now).contains("هارامي شرائي"));
    }

    @Test public void detectsThreeWhiteSoldiers() {
        long now=2000000000L;
        List<XausSpotFeed.Candle> bars=Arrays.asList(
            new XausSpotFeed.Candle(now-180,100,102.5,99.5,102,10,true),
            new XausSpotFeed.Candle(now-120,102,104.5,101.5,104,10,true),
            new XausSpotFeed.Candle(now-60,104,106.5,103.5,106,10,true));
        assertTrue(JapaneseCandleExpert.analyze(bars,"M1",now).contains("ثلاثة جنود بيض"));
    }
}
