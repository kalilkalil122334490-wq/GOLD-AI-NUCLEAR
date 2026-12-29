package com.goldainuclear.app;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class PendingOrderShadowSimulatorTest {
    private XausSpotFeed.Candle bar(long t,double o,double h,double l,double c) {
        return new XausSpotFeed.Candle(t,o,h,l,c,0,true);
    }
    private List<XausSpotFeed.Candle> flatHistory(int n) {
        List<XausSpotFeed.Candle> out=new ArrayList<>();
        for(int i=0;i<n;i++) out.add(bar((i+1)*60,2000,2001,1999,2000));
        return out;
    }

    @Test public void strategyKeysAreIndependentByTypeTimeframeAndExpiry() {
        java.util.Set<String> keys=new java.util.HashSet<>();
        for(PendingOrderPlan.Type t:PendingOrderPlan.Type.values())
            keys.add(PendingOrderShadowSimulator.strategyKey(t,"M15",12));
        assertEquals(4,keys.size());
        assertNotEquals(PendingOrderShadowSimulator.strategyKey(PendingOrderPlan.Type.BUY_LIMIT,"M15",12),
            PendingOrderShadowSimulator.strategyKey(PendingOrderPlan.Type.BUY_LIMIT,"H1",12));
        assertNotEquals(PendingOrderShadowSimulator.strategyKey(PendingOrderPlan.Type.BUY_LIMIT,"M15",12),
            PendingOrderShadowSimulator.strategyKey(PendingOrderPlan.Type.BUY_LIMIT,"M15",24));
    }

    @Test public void insufficientHistoryProducesNoInventedSamples() {
        PendingOrderShadowSimulator.Stats s=PendingOrderShadowSimulator.replay(
            flatHistory(10),PendingOrderPlan.Type.BUY_LIMIT,"M1",10);
        assertEquals(0,s.completedSamples());
        assertFalse(s.probability().eligible);
    }

    @Test public void rejectsIncompleteOrUnorderedOhlc() {
        List<XausSpotFeed.Candle> bars=flatHistory(20);
        bars.set(18, new XausSpotFeed.Candle(1,2000,2001,1999,2000,0,true));
        try {
            PendingOrderShadowSimulator.replay(bars,PendingOrderPlan.Type.SELL_STOP,"M1",5);
            fail("timestamps must be strictly increasing");
        } catch(IllegalArgumentException expected) { }
    }

    @Test public void replayNeverCountsNoTriggerAsLossOrWin() {
        List<XausSpotFeed.Candle> bars=flatHistory(40);
        PendingOrderShadowSimulator.Stats s=PendingOrderShadowSimulator.replay(
            bars,PendingOrderPlan.Type.BUY_STOP,"M1",3);
        assertEquals(0,s.wins);
        assertEquals(0,s.losses);
        assertTrue(s.noTrigger>0);
        assertEquals(0,s.completedSamples());
    }

    @Test public void allFourTypesHaveSeparateReplayBuckets() {
        List<XausSpotFeed.Candle> bars=flatHistory(40);
        for(PendingOrderPlan.Type t:PendingOrderPlan.Type.values()) {
            PendingOrderShadowSimulator.Stats s=PendingOrderShadowSimulator.replay(bars,t,"M5",5);
            assertEquals(t,s.type);
            assertEquals(PendingOrderShadowSimulator.strategyKey(t,"M5",5),s.strategyId);
        }
    }
}
