package com.goldainuclear.app;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.ArrayList;
import java.util.List;

public class SampledSignalEngineTest {
    private List<XausSpotFeed.Candle> candles(long seconds, boolean rising) {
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

    @Test public void twoAlignedShortFramesCanIssueSignalWithoutFiftyHistoricalOutcomes() {
        long now=System.currentTimeMillis()/1000L;
        SampledSignalEngine.Result result=SampledSignalEngine.consensus(
            null,candles(300,true),candles(900,true),null,null,null,null,
            3504.0,now,0,0);
        assertEquals("BUY",result.direction);
        assertTrue(result.stop>0);
        assertTrue(result.target1>result.entry);
        assertTrue(result.target6>result.target5);
        assertTrue(result.detail.contains("لا تمنع الإشارة الفنية"));
    }

    @Test public void conflictingReadyShortFramesRemainWait() {
        long now=System.currentTimeMillis()/1000L;
        SampledSignalEngine.Result result=SampledSignalEngine.consensus(
            candles(60,false),candles(300,true),candles(900,true),null,null,null,null,
            3504.0,now,0,0);
        assertEquals("WAIT",result.direction);
        assertTrue(result.detail.contains("تعارض اتجاهي"));
    }

    @Test public void staleQuoteNeverIssuesSignal() {
        long now=System.currentTimeMillis()/1000L;
        SampledSignalEngine.Result result=SampledSignalEngine.consensus(
            candles(60,true),candles(300,true),candles(900,true),null,null,null,null,
            3504.0,now-121,100,0);
        assertEquals("WAIT",result.direction);
        assertTrue(result.detail.contains("غير حديث"));
    }
}
