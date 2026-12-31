package com.goldainuclear.app;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class JapaneseCandleExpertTest {
    private XausSpotFeed.Candle c(double o,double h,double l,double close) {
        return new XausSpotFeed.Candle(1L,o,h,l,close,10,true);
    }
    @Test public void rejectsInsufficientAndPartialBars() {
        assertTrue(JapaneseCandleExpert.analyze(Collections.singletonList(c(10,11,9,10.5)),"M1").contains("انتظار"));
        XausSpotFeed.Candle partial=new XausSpotFeed.Candle(1L,10,11,9,10.5,1,false);
        assertTrue(JapaneseCandleExpert.analyze(Arrays.asList(partial,partial,partial),"M1").contains("مكتملة"));
    }
    @Test public void identifiesDojiAndReportsWicks() {
        String report=JapaneseCandleExpert.analyze(Arrays.asList(c(10,11,9,10),c(10,11,9,10.02),c(10,11,9,10.01)),"M5");
        assertTrue(report.contains("دوجي"));
        assertTrue(report.contains("الظل العلوي"));
        assertTrue(report.contains("WAIT"));
    }
    @Test public void identifiesBullishEngulfing() {
        String report=JapaneseCandleExpert.analyze(Arrays.asList(c(10,11,9,9.5),c(9.5,10,9,9.2),c(9.0,10.2,8.9,10.0)),"M15");
        assertTrue(report.contains("ابتلاع شرائي"));
    }
    @Test public void identifiesHammerShape() {
        String report=JapaneseCandleExpert.analyze(Arrays.asList(c(10,10.2,9.8,10),c(10,10.2,9.8,10),c(9.9,10.05,9.0,10.0)),"H1");
        assertTrue(report.contains("مطرقة"));
    }
    @Test public void ignoresMalformedOhlcBars() {
        String report=JapaneseCandleExpert.analyze(Arrays.asList(c(10,11,9,10),c(10,9,8,10),c(10,11,9,10)),"M1");
        assertTrue(report.contains("مكتملة"));
    }
}
