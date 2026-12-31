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


    private List<XausSpotFeed.Candle> scenario(PendingOrderPlan.Type type,boolean loss,boolean ambiguous) {
        List<XausSpotFeed.Candle> out=new ArrayList<>();
        for(int i=0;i<15;i++)out.add(bar(i*900+1,2000,2001,1999,2000));
        out.add(bar(15*900+1,2000,2001,1999,2000)); // candidate; levels use only preceding bars
        switch(type) {
            case BUY_LIMIT:
                out.add(bar(16*900+1,1999.2,1999.5,1999.0,1999.2));
                out.add(bar(17*900+1,1999.5,2001.0,1999.2,2000.5));
                break;
            case SELL_LIMIT:
                out.add(bar(16*900+1,2000.8,2001.0,2000.5,2000.8));
                out.add(bar(17*900+1,2000.5,2000.8,1999.0,1999.5));
                break;
            case BUY_STOP:
                out.add(bar(16*900+1,2001.5,ambiguous?2004.0:2002.0,ambiguous?1999.0:2000.9,2001.5));
                out.add(bar(17*900+1,loss?2000.0:2001.5,loss?2002.0:2004.0,loss?1999.0:2000.0,loss?2000.0:2003.5));
                break;
            case SELL_STOP:
                out.add(bar(16*900+1,1998.5,1999.1,1998.0,1998.5));
                out.add(bar(17*900+1,loss?1999.0:1998.5,loss?2001.0:2000.0,loss?1997.0:1995.0,loss?1999.0:1996.0));
                break;
        }
        out.add(bar(18*900+1,2000,2001,1999,2000)); // final candle excluded from outcomes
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


    @Test public void eachPendingTypeCanResolveAHistoricalTp1Win() {
        for(PendingOrderPlan.Type type:PendingOrderPlan.Type.values()) {
            PendingOrderShadowSimulator.Stats stats=PendingOrderShadowSimulator.replay(
                scenario(type,false,false),type,"M15",2);
            assertEquals(type.name(),1,stats.wins);
            assertEquals(type.name(),0,stats.losses);
            assertEquals(type.name(),0,stats.ambiguous);
        }
    }

    @Test public void activatedPendingOrderWithoutTpOrSlIsCountedAsInsufficient() {
        List<XausSpotFeed.Candle> bars=scenario(PendingOrderPlan.Type.BUY_STOP,false,false);
        // Keep the trigger candle, but make the following candle remain between SL and TP.
        bars.set(17,bar(17*900+1,2001.5,2001.7,2001.3,2001.5));
        PendingOrderShadowSimulator.Stats stats=PendingOrderShadowSimulator.replay(
            bars,PendingOrderPlan.Type.BUY_STOP,"M15",2);
        assertEquals(0,stats.wins);
        assertEquals(0,stats.losses);
        assertEquals(1,stats.insufficient);
        assertEquals(0,stats.completedSamples());
        assertFalse(stats.probability().eligible);
    }

    @Test public void stopLossIsCountedAsLossForBuyAndSellStops() {
        for(PendingOrderPlan.Type type:new PendingOrderPlan.Type[]{
                PendingOrderPlan.Type.BUY_STOP,PendingOrderPlan.Type.SELL_STOP}) {
            PendingOrderShadowSimulator.Stats stats=PendingOrderShadowSimulator.replay(
                scenario(type,true,false),type,"M15",2);
            assertEquals(0,stats.wins);
            assertEquals(1,stats.losses);
        }
    }

    @Test public void activationAndTargetInSameCandleIsExcludedAsAmbiguous() {
        List<XausSpotFeed.Candle> bars=scenario(PendingOrderPlan.Type.BUY_STOP,false,false);
        XausSpotFeed.Candle activation=bars.get(16);
        bars.set(16,bar(activation.timestamp,activation.open,2005.0,activation.low,2004.0));
        PendingOrderShadowSimulator.Stats stats=PendingOrderShadowSimulator.replay(
            bars,PendingOrderPlan.Type.BUY_STOP,"M15",2);
        assertEquals(0,stats.wins);
        assertEquals(0,stats.losses);
        assertEquals(1,stats.ambiguous);
    }

    @Test public void sameCandleStopAndTargetIsExcludedAsAmbiguous() {
        PendingOrderShadowSimulator.Stats stats=PendingOrderShadowSimulator.replay(
            scenario(PendingOrderPlan.Type.BUY_STOP,false,true),
            PendingOrderPlan.Type.BUY_STOP,"M15",2);
        assertEquals(0,stats.wins);
        assertEquals(0,stats.losses);
        assertEquals(1,stats.ambiguous);
    }

    @Test public void factoryRequiresSameTypeGateAndBuildsSixOrderedTargets() {
        for(PendingOrderPlan.Type type:PendingOrderPlan.Type.values()) {
            PendingOrderShadowSimulator.Stats stats=new PendingOrderShadowSimulator.Stats(
                type,"M15",1,50,0,0,0);
            PendingOrderPlan plan=PendingOrderPlanFactory.create(type,stats,flatHistory(40),
                1999.9,2000.1,2,1000000L,"سبب فني موثق","إبطال عند تجاوز الوقف");
            assertEquals(type,plan.type);
            assertEquals(50,plan.completedSamples);
            assertTrue(plan.passesProbabilityGate());
            if(PendingOrderPlan.isBuy(type)) {
                assertTrue(plan.stop<plan.trigger);
                assertTrue(plan.tp1<plan.tp6);
            } else {
                assertTrue(plan.stop>plan.trigger);
                assertTrue(plan.tp1>plan.tp6);
            }
        }
    }


    @Test public void legacyMidPriceFactoryPathIsDisabled() {
        PendingOrderShadowSimulator.Stats stats=new PendingOrderShadowSimulator.Stats(
            PendingOrderPlan.Type.BUY_LIMIT,"M15",1,50,0,0,0);
        try {
            PendingOrderPlanFactory.create(PendingOrderPlan.Type.BUY_LIMIT,stats,
                2000,2,1000000L,"سبب","إبطال");
            fail("mid-price-only factory must not create a pending plan");
        } catch(IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Bid/Ask"));
        }
    }

    @Test public void factoryRejectsMissingMarketStructureEvenWithQualifiedStatistics() {
        PendingOrderShadowSimulator.Stats stats=new PendingOrderShadowSimulator.Stats(
            PendingOrderPlan.Type.BUY_LIMIT,"M15",1,50,0,0,0);
        try {
            PendingOrderPlanFactory.create(PendingOrderPlan.Type.BUY_LIMIT,stats,
                flatHistory(40),1998.5,1998.6,2,1000000L,"سبب","إبطال");
            fail("missing support below quote must not produce a plan");
        } catch(IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("لا يوجد دعم"));
        }
    }

    @Test public void finalFormingCandleIsAllowedButNeverUsedForOutcome() {
        List<XausSpotFeed.Candle> bars=scenario(PendingOrderPlan.Type.BUY_STOP,false,false);
        bars.set(bars.size()-1,new XausSpotFeed.Candle(19*900,2000,2002,1998,2001,1,false));
        PendingOrderShadowSimulator.Stats stats=PendingOrderShadowSimulator.replay(
            bars,PendingOrderPlan.Type.BUY_STOP,"M15",2);
        assertEquals(1,stats.wins);
        assertEquals(0,stats.losses);
    }

    @Test public void formingCandleInsideHistoryIsRejected() {
        List<XausSpotFeed.Candle> bars=scenario(PendingOrderPlan.Type.BUY_STOP,false,false);
        bars.set(10,new XausSpotFeed.Candle(11*900,2000,2001,1999,2000,1,false));
        try {
            PendingOrderShadowSimulator.replay(bars,PendingOrderPlan.Type.BUY_STOP,"M15",2);
            fail("forming candle must only be allowed at the tail");
        } catch(IllegalArgumentException expected) { }
    }


    @Test public void replaySkipsCandidatesAcrossMissingTimeframeBars() {
        List<XausSpotFeed.Candle> bars=scenario(PendingOrderPlan.Type.BUY_STOP,false,false);
        for(int i=16;i<bars.size();i++){ XausSpotFeed.Candle b=bars.get(i); bars.set(i,bar(b.timestamp+900,b.open,b.high,b.low,b.close)); } // gap before activation
        PendingOrderShadowSimulator.Stats stats=PendingOrderShadowSimulator.replay(
            bars,PendingOrderPlan.Type.BUY_STOP,"M15",2);
        assertEquals(0,stats.completedSamples());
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
