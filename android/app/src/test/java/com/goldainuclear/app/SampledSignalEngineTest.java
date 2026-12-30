package com.goldainuclear.app;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.ArrayList;
import java.util.List;

public class SampledSignalEngineTest {\n    // Test-only adapter: production call sites must supply real Bid/Ask/spread.
    private SampledSignalEngine.Result consensusWithSyntheticTestQuote(
            List<XausSpotFeed.Candle> m1,List<XausSpotFeed.Candle> m5,
            List<XausSpotFeed.Candle> m15,List<XausSpotFeed.Candle> m30,
            List<XausSpotFeed.Candle> h1,List<XausSpotFeed.Candle> h4,
            List<XausSpotFeed.Candle> d1,double price,long quoteTime,
            int wins,int losses) {
        return SampledSignalEngine.consensus(m1,m5,m15,m30,h1,h4,d1,
            price-0.05,price+0.05,0.10,price,quoteTime,wins,losses);
    }



    private SampledSignalEngine.Result consensusWithSyntheticTestQuote(
            List<XausSpotFeed.Candle> m1,List<XausSpotFeed.Candle> m5,
            List<XausSpotFeed.Candle> m15,List<XausSpotFeed.Candle> m30,
            List<XausSpotFeed.Candle> h1,List<XausSpotFeed.Candle> h4,
            List<XausSpotFeed.Candle> d1,double bid,double ask,double spread,
            double price,long quoteTime,int wins,int losses) {
        return SampledSignalEngine.consensus(m1,m5,m15,m30,h1,h4,d1,
            bid,ask,spread,price,quoteTime,wins,losses);
    }
\n    private List<XausSpotFeed.Candle> candles(long seconds, boolean rising) {
        long now=System.currentTimeMillis()/1000L;
        long bucket=(now/seconds)*seconds;
        List<XausSpotFeed.Candle> bars=new ArrayList<>();
        for(int i=0;i<36;i++) {
            double close=rising?3500.0+i*0.10:3503.5-i*0.10;
            double open=rising?close-0.05:close+0.05;
            double high=rising?close+0.15:close+0.25;
            double low=rising?close-0.25:close-0.15;
            bars.add(new XausSpotFeed.Candle(bucket-35*seconds+i*seconds,
                open,high,low,close,0,true));
        }
        return bars;
    }

    @Test public void alignedTechnicalCandidateWaitsUntilEightyPercentIsHistoricallyProven() {
        long now=System.currentTimeMillis()/1000L;
        SampledSignalEngine.Result result=consensusWithSyntheticTestQuote(
            null,candles(300,true),candles(900,true),null,null,null,null,
            3504.0,now,0,0);
        assertEquals("WAIT",result.direction);
        assertEquals("BUY",result.candidateDirection);
        assertTrue(result.stop>0);
        assertTrue(result.target1>result.entry);
        assertTrue(result.target6>result.target5);
        assertTrue(result.detail.contains("50 نتيجة"));
    }

    @Test public void calibratedEightyPercentLowerBoundAllowsAlignedSignal() {
        long now=System.currentTimeMillis()/1000L;
        SampledSignalEngine.Result result=consensusWithSyntheticTestQuote(
            null,candles(300,true),candles(900,true),null,null,null,null,
            3504.0,now,50,0);
        assertEquals("BUY",result.direction);
        assertTrue(result.detail.contains("اجتازت المعايرة التاريخية"));
        assertTrue(result.target6>result.target5);
    }

    @Test public void observedRateBelowConservativeEightyPercentBoundRemainsWait() {
        long now=System.currentTimeMillis()/1000L;
        SampledSignalEngine.Result result=consensusWithSyntheticTestQuote(
            null,candles(300,true),candles(900,true),null,null,null,null,
            3504.0,now,45,5);
        assertEquals("WAIT",result.direction);
        assertEquals("BUY",result.candidateDirection);
    }

    @Test public void conflictingReadyShortFramesRemainWait() {
        long now=System.currentTimeMillis()/1000L;
        SampledSignalEngine.Result result=consensusWithSyntheticTestQuote(
            candles(60,false),candles(300,true),candles(900,true),null,null,null,null,
            3504.0,now,0,0);
        assertEquals("WAIT",result.direction);
        assertTrue(result.detail.contains("تعارض اتجاهي"));
    }

    @Test public void buyEntryUsesAskRatherThanMidPrice() {
        long now=System.currentTimeMillis()/1000L;
        SampledSignalEngine.Result result=consensusWithSyntheticTestQuote(
            null,candles(300,true),candles(900,true),null,null,null,null,
            3503.90,3504.10,0.20,3504.00,now,50,0);
        assertEquals("BUY",result.direction);
        assertEquals(3504.10,result.entry,0.000001);
    }

    @Test public void sellEntryUsesBidRatherThanMidPrice() {
        long now=System.currentTimeMillis()/1000L;
        SampledSignalEngine.Result result=consensusWithSyntheticTestQuote(
            null,candles(300,false),candles(900,false),null,null,null,null,
            3503.90,3504.10,0.20,3504.00,now,50,0);
        assertEquals("SELL",result.direction);
        assertEquals(3503.90,result.entry,0.000001);
    }

    @Test public void mismatchedSpreadCannotIssueSignal() {
        long now=System.currentTimeMillis()/1000L;
        SampledSignalEngine.Result result=consensusWithSyntheticTestQuote(
            null,candles(300,true),candles(900,true),null,null,null,null,
            3503.90,3504.10,0.05,3504.00,now,50,0);
        assertEquals("WAIT",result.direction);
        assertTrue(result.detail.contains("Bid/Ask"));
    }

    @Test public void staleQuoteNeverIssuesSignal() {
        long now=System.currentTimeMillis()/1000L;
        SampledSignalEngine.Result result=consensusWithSyntheticTestQuote(
            candles(60,true),candles(300,true),candles(900,true),null,null,null,null,
            3504.0,now-121,100,0);
        assertEquals("WAIT",result.direction);
        assertTrue(result.detail.contains("غير حديث"));
    }
}
