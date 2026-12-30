package com.goldainuclear.app;

import java.util.List;

/**
 * Causal market-structure levels for informational pending scenarios.
 * Only candles at or before endIndex are visible; pivots require two confirming
 * bars on each side, so no candle after endIndex can influence a setup.
 */
final class PendingMarketStructure {
    static final int LOOKBACK_BARS = 40;
    static final int PIVOT_WING = 2;
    static final double ENTRY_BUFFER_ATR = 0.15;
    static final double INVALIDATION_BUFFER_ATR = 0.25;
    static final double STOP_BUFFER_ATR = 0.50;
    static final double MAX_LEVEL_DISTANCE_ATR = 2.5;

    static final class Setup {
        final double support, resistance, trigger, stop, invalidation, risk;
        final boolean usedConfirmedPivots;
        Setup(double support,double resistance,double trigger,double stop,
              double invalidation,double risk,boolean usedConfirmedPivots) {
            this.support=support;this.resistance=resistance;this.trigger=trigger;
            this.stop=stop;this.invalidation=invalidation;this.risk=risk;
            this.usedConfirmedPivots=usedConfirmedPivots;
        }
        double target(int n,boolean buy) { return trigger+(buy?1:-1)*risk*n; }
    }

    static Setup find(List<XausSpotFeed.Candle> bars,int endIndex,
                      PendingOrderPlan.Type type,double referencePrice,double atr) {
        if(bars==null||type==null||!finite(referencePrice)||referencePrice<=0
                ||!finite(atr)||atr<=0||endIndex<0||endIndex>=bars.size()) return null;
        int start=Math.max(0,endIndex-LOOKBACK_BARS+1);
        if(endIndex-start+1<PIVOT_WING*2+5)return null;
        double support=Double.NEGATIVE_INFINITY,resistance=Double.POSITIVE_INFINITY;
        boolean foundSupport=false,foundResistance=false;
        for(int i=start+PIVOT_WING;i<=endIndex-PIVOT_WING;i++) {
            XausSpotFeed.Candle p=bars.get(i);
            if(!valid(p))return null;
            boolean pivotLow=true,pivotHigh=true;
            for(int k=1;k<=PIVOT_WING;k++) {
                XausSpotFeed.Candle left=bars.get(i-k),right=bars.get(i+k);
                if(!valid(left)||!valid(right))return null;
                if(p.low>left.low||p.low>right.low)pivotLow=false;
                if(p.high<left.high||p.high<right.high)pivotHigh=false;
            }
            if(pivotLow&&p.low<referencePrice&&(!foundSupport||p.low>support)) {
                support=p.low;foundSupport=true;
            }
            if(pivotHigh&&p.high>referencePrice&&(!foundResistance||p.high<resistance)) {
                resistance=p.high;foundResistance=true;
            }
        }
        boolean confirmed=foundSupport&&foundResistance;
        if(!foundSupport||!foundResistance) {
            support=Double.POSITIVE_INFINITY;resistance=Double.NEGATIVE_INFINITY;
            for(int i=start;i<=endIndex;i++) {
                XausSpotFeed.Candle b=bars.get(i);
                if(!valid(b))return null;
                support=Math.min(support,b.low);
                resistance=Math.max(resistance,b.high);
            }
            foundSupport=support<referencePrice;
            foundResistance=resistance>referencePrice;
        }
        if(!foundSupport||!foundResistance||!(support<referencePrice&&referencePrice<resistance)
                ||resistance-support<0.5*atr
                ||referencePrice-support>MAX_LEVEL_DISTANCE_ATR*atr
                ||resistance-referencePrice>MAX_LEVEL_DISTANCE_ATR*atr)return null;

        boolean buy=PendingOrderPlan.isBuy(type);
        double trigger,stop,invalidation,risk;
        switch(type) {
            case BUY_LIMIT:
                trigger=support+ENTRY_BUFFER_ATR*atr;
                stop=support-STOP_BUFFER_ATR*atr;
                risk=trigger-stop;invalidation=stop;
                if(!(trigger<referencePrice))return null;
                break;
            case SELL_LIMIT:
                trigger=resistance-ENTRY_BUFFER_ATR*atr;
                stop=resistance+STOP_BUFFER_ATR*atr;
                risk=stop-trigger;invalidation=stop;
                if(!(trigger>referencePrice))return null;
                break;
            case BUY_STOP:
                trigger=resistance+ENTRY_BUFFER_ATR*atr;
                risk=Math.max(atr,trigger-(resistance-STOP_BUFFER_ATR*atr));
                stop=trigger-risk;invalidation=resistance-INVALIDATION_BUFFER_ATR*atr;
                if(!(trigger>referencePrice&&stop<invalidation&&invalidation<trigger))return null;
                break;
            case SELL_STOP:
                trigger=support-ENTRY_BUFFER_ATR*atr;
                risk=Math.max(atr,(support+STOP_BUFFER_ATR*atr)-trigger);
                stop=trigger+risk;invalidation=support+INVALIDATION_BUFFER_ATR*atr;
                if(!(trigger<referencePrice&&stop>invalidation&&invalidation>trigger))return null;
                break;
            default:return null;
        }
        if(!finite(trigger)||!finite(stop)||!finite(risk)||risk<=0)return null;
        return new Setup(support,resistance,trigger,stop,invalidation,risk,confirmed);
    }

    private static boolean valid(XausSpotFeed.Candle b) {
        return b!=null&&b.fullOhlc&&finite(b.open)&&finite(b.high)&&finite(b.low)&&finite(b.close)
            &&b.low>0&&b.high>=b.low&&b.open>=b.low&&b.open<=b.high
            &&b.close>=b.low&&b.close<=b.high;
    }
    private static boolean finite(double v){return !Double.isNaN(v)&&!Double.isInfinite(v);}
    private PendingMarketStructure(){}
}
