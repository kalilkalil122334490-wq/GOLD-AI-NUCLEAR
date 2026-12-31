package com.goldainuclear.app;

import java.util.List;

/**
 * Causal market-structure levels for informational pending scenarios.
 * Only candles at or before endIndex are visible; pivots require two confirming
 * bars on each side, so no candle after endIndex can influence a setup.
 * Sweep detection is an OHLC wick-and-reclaim proxy, not order-book depth data.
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
        final boolean usedConfirmedPivots, bullishLiquiditySweep, bearishLiquiditySweep;
        Setup(double support,double resistance,double trigger,double stop,
              double invalidation,double risk,boolean usedConfirmedPivots,
              boolean bullishLiquiditySweep,boolean bearishLiquiditySweep) {
            this.support=support;this.resistance=resistance;this.trigger=trigger;
            this.stop=stop;this.invalidation=invalidation;this.risk=risk;
            this.usedConfirmedPivots=usedConfirmedPivots;
            this.bullishLiquiditySweep=bullishLiquiditySweep;
            this.bearishLiquiditySweep=bearishLiquiditySweep;
        }
        double target(int n,boolean buy) { return trigger+(buy?1:-1)*risk*n; }
    }

    static Setup find(List<XausSpotFeed.Candle> bars,int endIndex,
                      PendingOrderPlan.Type type,double referencePrice,double atr) {
        if(bars==null||type==null||!finite(referencePrice)||referencePrice<=0
                ||!finite(atr)||atr<=0||endIndex<0||endIndex>=bars.size()) return null;
        // endIndex is the latest completed candidate candle; structure levels use only earlier bars.
        int levelEnd=endIndex-1;
        int start=Math.max(0,levelEnd-LOOKBACK_BARS+1);
        if(levelEnd-start+1<PIVOT_WING*2+5)return null;
        XausSpotFeed.Candle candidate=bars.get(endIndex);
        if(!valid(candidate))return null;
        double support=Double.NEGATIVE_INFINITY,resistance=Double.POSITIVE_INFINITY;
        boolean foundSupport=false,foundResistance=false;
        for(int i=start+PIVOT_WING;i<=levelEnd-PIVOT_WING;i++) {
            XausSpotFeed.Candle p=bars.get(i);
            if(!valid(p))return null;
            boolean pivotLow=true,pivotHigh=true;
            for(int k=1;k<=PIVOT_WING;k++) {
                XausSpotFeed.Candle left=bars.get(i-k),right=bars.get(i+k);
                if(!valid(left)||!valid(right))return null;
                // Require strict separation from every wing bar. This prevents equal
                // range-floor/ceiling candles from being misclassified as confirmed pivots.
                if(!(p.low<left.low&&p.low<right.low))pivotLow=false;
                if(!(p.high>left.high&&p.high>right.high))pivotHigh=false;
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
            for(int i=start;i<=levelEnd;i++) {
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

        boolean bullishSweep=candidate.low<support-0.10*atr && candidate.close>support;
        boolean bearishSweep=candidate.high>resistance+0.10*atr && candidate.close<resistance;
        boolean buy=PendingOrderPlan.isBuy(type);
        double trigger,stop,invalidation,risk;
        switch(type) {
            case BUY_LIMIT:
                if(bearishSweep)return null;
                trigger=support+(bullishSweep?0.05:ENTRY_BUFFER_ATR)*atr;
                stop=support-STOP_BUFFER_ATR*atr;
                risk=trigger-stop;invalidation=stop;
                if(!(trigger<referencePrice))return null;
                break;
            case SELL_LIMIT:
                if(bullishSweep)return null;
                trigger=resistance-(bearishSweep?0.05:ENTRY_BUFFER_ATR)*atr;
                stop=resistance+STOP_BUFFER_ATR*atr;
                risk=stop-trigger;invalidation=stop;
                if(!(trigger>referencePrice))return null;
                break;
            case BUY_STOP:
                if(bearishSweep)return null; // reject an upside liquidity grab that closed back below resistance
                trigger=resistance+ENTRY_BUFFER_ATR*atr;
                risk=Math.max(atr,trigger-(resistance-STOP_BUFFER_ATR*atr));
                stop=trigger-risk;invalidation=resistance-INVALIDATION_BUFFER_ATR*atr;
                if(!(trigger>referencePrice&&stop<invalidation&&invalidation<trigger))return null;
                break;
            case SELL_STOP:
                if(bullishSweep)return null; // reject a downside liquidity grab that closed back above support
                trigger=support-ENTRY_BUFFER_ATR*atr;
                risk=Math.max(atr,(support+STOP_BUFFER_ATR*atr)-trigger);
                stop=trigger+risk;invalidation=support+INVALIDATION_BUFFER_ATR*atr;
                if(!(trigger<referencePrice&&stop>invalidation&&invalidation>trigger))return null;
                break;
            default:return null;
        }
        if(!finite(trigger)||!finite(stop)||!finite(risk)||risk<=0)return null;
        return new Setup(support,resistance,trigger,stop,invalidation,risk,confirmed,bullishSweep,bearishSweep);
    }

    private static boolean valid(XausSpotFeed.Candle b) {
        return b!=null&&b.fullOhlc&&finite(b.open)&&finite(b.high)&&finite(b.low)&&finite(b.close)
            &&b.low>0&&b.high>=b.low&&b.open>=b.low&&b.open<=b.high
            &&b.close>=b.low&&b.close<=b.high;
    }
    private static boolean finite(double v){return !Double.isNaN(v)&&!Double.isInfinite(v);}
    private PendingMarketStructure(){}
}
