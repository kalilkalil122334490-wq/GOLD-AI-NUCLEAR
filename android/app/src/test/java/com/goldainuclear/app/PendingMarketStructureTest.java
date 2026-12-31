package com.goldainuclear.app;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class PendingMarketStructureTest {
    private XausSpotFeed.Candle bar(int i,double high,double low) {
        double close=(high+low)/2.0;
        return new XausSpotFeed.Candle((i+1)*900,close,high,low,close,0,true);
    }
    private List<XausSpotFeed.Candle> range() {
        List<XausSpotFeed.Candle> bars=new ArrayList<>();
        for(int i=0;i<20;i++)bars.add(bar(i,2001,1999));
        bars.set(7,bar(7,2000,1998));
        bars.set(8,bar(8,2000.5,1998.5));
        bars.set(9,bar(9,2001,1999));
        bars.set(11,bar(11,2002,2000));
        bars.set(12,bar(12,2001.5,1999.5));
        bars.set(13,bar(13,2001,1999));
        return bars;
    }

    @Test public void createsAllFourPendingTypesFromSupportAndResistance() {
        List<XausSpotFeed.Candle> bars=range();
        for(PendingOrderPlan.Type type:PendingOrderPlan.Type.values()) {
            PendingMarketStructure.Setup s=PendingMarketStructure.find(bars,19,type,2000.5,1.0);
            assertNotNull(type.name(),s);
            assertTrue(type.name(),s.support<2000.5);
            assertTrue(type.name(),s.resistance>2000.5);
            assertTrue(type.name(),s.risk>0);
            if(PendingOrderPlan.isBuy(type)) {
                assertTrue(type.name(),s.stop<s.trigger);
                assertTrue(type.name(),s.target(6,true)>s.target(5,true));
            } else {
                assertTrue(type.name(),s.stop>s.trigger);
                assertTrue(type.name(),s.target(6,false)<s.target(5,false));
            }
        }
    }

    @Test public void usesConfirmedSwingHighAndLowWhenAvailable() {
        PendingMarketStructure.Setup s=PendingMarketStructure.find(
            range(),19,PendingOrderPlan.Type.BUY_STOP,2000.5,1.0);
        assertNotNull(s);
        assertTrue(s.usedConfirmedPivots);
        assertEquals(1998.0,s.support,0.000001);
        assertEquals(2002.0,s.resistance,0.000001);
    }

    @Test public void futureBarsCannotChangeEarlierStructureSetup() {
        List<XausSpotFeed.Candle> bars=range();
        PendingMarketStructure.Setup before=PendingMarketStructure.find(
            bars,19,PendingOrderPlan.Type.BUY_STOP,2000.5,1.0);
        bars.add(bar(20,2050,1950));
        PendingMarketStructure.Setup after=PendingMarketStructure.find(
            bars,19,PendingOrderPlan.Type.BUY_STOP,2000.5,1.0);
        assertNotNull(before);assertNotNull(after);
        assertEquals(before.support,after.support,0.000001);
        assertEquals(before.resistance,after.resistance,0.000001);
        assertEquals(before.trigger,after.trigger,0.000001);
    }

    @Test public void insufficientOrOneSidedStructureProducesNoPlan() {
        List<XausSpotFeed.Candle> shortBars=new ArrayList<>();
        for(int i=0;i<5;i++)shortBars.add(bar(i,2001,1999));
        assertNull(PendingMarketStructure.find(shortBars,4,
            PendingOrderPlan.Type.BUY_LIMIT,2000,1));
        List<XausSpotFeed.Candle> oneSided=new ArrayList<>();
        for(int i=0;i<20;i++)oneSided.add(bar(i,2001,2000));
        assertNull(PendingMarketStructure.find(oneSided,19,
            PendingOrderPlan.Type.BUY_LIMIT,1999,1));
    }

    @Test public void bullishLiquiditySweepSupportsBuyLimitAndBlocksSellStop() {
        List<XausSpotFeed.Candle> bars=range();
        bars.set(19,bar(19,2000.0,1997.5));
        // Keep reference price within MAX_LEVEL_DISTANCE_ATR of both levels.
        PendingMarketStructure.Setup buy=PendingMarketStructure.find(
            bars,19,PendingOrderPlan.Type.BUY_LIMIT,2000.5,1.0);
        assertNotNull(buy);
        assertTrue(buy.bullishLiquiditySweep);
        assertNull(PendingMarketStructure.find(
            bars,19,PendingOrderPlan.Type.SELL_STOP,2000.5,1.0));
    }

    @Test public void bearishLiquiditySweepSupportsSellLimitAndBlocksBuyStop() {
        List<XausSpotFeed.Candle> bars=range();
        bars.set(19,bar(19,2002.5,2000.0));
        PendingMarketStructure.Setup sell=PendingMarketStructure.find(
            bars,19,PendingOrderPlan.Type.SELL_LIMIT,2000.5,1.0);
        assertNotNull(sell);
        assertTrue(sell.bearishLiquiditySweep);
        assertNull(PendingMarketStructure.find(
            bars,19,PendingOrderPlan.Type.BUY_STOP,2000.5,1.0));
    }

    @Test public void limitAndStopEntriesAreOnCorrectSidesOfMarket() {
        List<XausSpotFeed.Candle> bars=range();
        PendingMarketStructure.Setup buyLimit=PendingMarketStructure.find(
            bars,19,PendingOrderPlan.Type.BUY_LIMIT,2000.5,1);
        PendingMarketStructure.Setup sellLimit=PendingMarketStructure.find(
            bars,19,PendingOrderPlan.Type.SELL_LIMIT,2000.5,1);
        PendingMarketStructure.Setup buyStop=PendingMarketStructure.find(
            bars,19,PendingOrderPlan.Type.BUY_STOP,2000.5,1);
        PendingMarketStructure.Setup sellStop=PendingMarketStructure.find(
            bars,19,PendingOrderPlan.Type.SELL_STOP,2000.5,1);
        assertTrue(buyLimit.trigger<2000.5);
        assertTrue(sellLimit.trigger>2000.5);
        assertTrue(buyStop.trigger>2000.5);
        assertTrue(sellStop.trigger<2000.5);
    }
}
