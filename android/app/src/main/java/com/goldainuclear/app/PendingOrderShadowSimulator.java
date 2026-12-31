package com.goldainuclear.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Historical, non-executing replay for pending-order calibration.
 * Uses completed OHLC candles only. The shared causal market-structure helper
 * derives swing/support/resistance levels and rejects reclaimed liquidity sweeps
 * using only candles through the candidate bar. ATR is limited to buffers and risk.
 * Future candles are used only for outcome resolution; live and replay setup logic match.
 */
final class PendingOrderShadowSimulator {
    static final int ATR_PERIOD = 14;

    enum Outcome { WIN, LOSS, AMBIGUOUS, NO_TRIGGER, INSUFFICIENT }

    static final class Stats {
        final PendingOrderPlan.Type type;
        final String timeframe;
        final int expiryBars, wins, losses, ambiguous, noTrigger, insufficient;
        final String strategyId;
        Stats(PendingOrderPlan.Type type, String timeframe, int expiryBars,
              int wins, int losses, int ambiguous, int noTrigger) {
            this(type,timeframe,expiryBars,wins,losses,ambiguous,noTrigger,0);
        }
        Stats(PendingOrderPlan.Type type, String timeframe, int expiryBars,
              int wins, int losses, int ambiguous, int noTrigger, int insufficient) {
            this.type=type; this.timeframe=timeframe; this.expiryBars=expiryBars;
            this.wins=wins; this.losses=losses; this.ambiguous=ambiguous;
            this.noTrigger=noTrigger; this.insufficient=insufficient;
            this.strategyId=strategyKey(type,timeframe,expiryBars);
        }
        int completedSamples(){ return wins+losses; }
        TradeWinProbabilityGate.Result probability(){
            return TradeWinProbabilityGate.evaluate(wins,losses);
        }
    }

    private static final class Candidate {
        final double trigger, stop, invalidation, target;
        Candidate(double trigger,double stop,double invalidation,double target){
            this.trigger=trigger;this.stop=stop;this.invalidation=invalidation;this.target=target;
        }
    }

    static String strategyKey(PendingOrderPlan.Type type,String timeframe,int expiryBars) {
        if(type==null || !validTimeframe(timeframe) || expiryBars<1)
            throw new IllegalArgumentException("نوع الأمر والإطار ومدة الصلاحية مطلوبة");
        return "XAUUSD:PENDING:"+type.name()+":"+timeframe+":STRUCTURE40:PIVOT2:SWEEP0.10:BUF0.15:SL0.50:ATR14:TP1-R1:EXP"+expiryBars+":v3";
    }

    static Stats replay(List<XausSpotFeed.Candle> candles, PendingOrderPlan.Type type,
                        String timeframe, int expiryBars) {
        strategyKey(type,timeframe,expiryBars); // validate and freeze the calibration identity
        if(candles==null || candles.size()<ATR_PERIOD+2)
            return new Stats(type,timeframe,expiryBars,0,0,0,0);

        List<XausSpotFeed.Candle> bars=new ArrayList<>(candles);
        validateBars(bars);
        int wins=0,losses=0,ambiguous=0,noTrigger=0,insufficient=0;
        long frameSeconds=timeframeSeconds(timeframe);
        // Anchor candidate selection to absolute candle time so a rolling 1000-bar
        // feed cannot shift the sample grid and recount the same historical setup.
        for(int i=ATR_PERIOD+1;i<bars.size()-1;i++) {
            XausSpotFeed.Candle base=bars.get(i);
            if(Math.floorMod(base.timestamp/frameSeconds,expiryBars+1)!=0) continue;
            if(!base.fullOhlc || !isContiguous(bars,i-ATR_PERIOD-1,Math.min(bars.size()-2,i+expiryBars),frameSeconds)) continue;
            double atr=atrBefore(bars,i);
            if(!finite(atr)||atr<=0) continue;
            Candidate c=buildCandidate(bars,i,base.close,atr,type);
            if(c==null) continue;
            Outcome outcome=evaluateCandidate(bars,i,c,type,expiryBars);
            switch(outcome) {
                case WIN: wins++; break;
                case LOSS: losses++; break;
                case AMBIGUOUS: ambiguous++; break;
                case NO_TRIGGER: noTrigger++; break;
                case INSUFFICIENT: insufficient++; break;
                default: break;
            }
        }
        return new Stats(type,timeframe,expiryBars,wins,losses,ambiguous,noTrigger,insufficient);
    }

    private static Outcome evaluateCandidate(List<XausSpotFeed.Candle> bars,int baseIndex,
                                               Candidate c,PendingOrderPlan.Type type,int expiryBars) {
        int last=Math.min(bars.size()-2,baseIndex+expiryBars);
        boolean activated=false;
        for(int j=baseIndex+1;j<=last;j++) {
            XausSpotFeed.Candle b=bars.get(j);
            boolean trigger=triggered(type,b,c.trigger);
            boolean activatedOnThisBar=false;
            if(!activated) {
                boolean invalidated=PendingOrderPlan.isBuy(type)
                    ? b.low<=c.invalidation : b.high>=c.invalidation;
                // OHLC cannot reveal which level was crossed first inside one candle.
                // Exclude that case rather than granting the setup a favorable fill.
                if(invalidated&&trigger) return Outcome.AMBIGUOUS;
                if(invalidated) return Outcome.NO_TRIGGER;
                if(!trigger) continue;
                activated=true;
                activatedOnThisBar=true;
            }
            boolean stopHit=PendingOrderPlan.isBuy(type)?b.low<=c.stop:b.high>=c.stop;
            boolean targetHit=PendingOrderPlan.isBuy(type)?b.high>=c.target:b.low<=c.target;
            // The candle that activates a pending order cannot also prove a TP/SL
            // outcome: OHLC does not reveal whether the exit level was crossed
            // before or after the entry level. Exclude rather than assume a fill.
            if(activatedOnThisBar&&(stopHit||targetHit)) return Outcome.AMBIGUOUS;
            if(stopHit&&targetHit) return Outcome.AMBIGUOUS;
            if(stopHit) return Outcome.LOSS;
            if(targetHit) return Outcome.WIN;
        }
        return activated?Outcome.INSUFFICIENT:Outcome.NO_TRIGGER;
    }

    private static boolean triggered(PendingOrderPlan.Type type,XausSpotFeed.Candle b,double level) {
        switch(type) {
            case BUY_LIMIT: return b.low<=level;
            case SELL_LIMIT: return b.high>=level;
            case BUY_STOP: return b.high>=level;
            case SELL_STOP: return b.low<=level;
            default: return false;
        }
    }

    /** Same causal market-structure algorithm used by the live plan factory. */
    private static Candidate buildCandidate(List<XausSpotFeed.Candle> bars,int structureEnd,
                                             double reference,double atr,PendingOrderPlan.Type type) {
        PendingMarketStructure.Setup setup=PendingMarketStructure.find(
            bars,structureEnd,type,reference,atr);
        if(setup==null)return null;
        return new Candidate(setup.trigger,setup.stop,setup.invalidation,
            setup.target(1,PendingOrderPlan.isBuy(type)));
    }

    /** ATR(14) from the 14 bars immediately before candidateIndex; candidate excluded. */
    static double latestCompletedAtr(List<XausSpotFeed.Candle> candles) {
        if(candles==null || candles.size()<ATR_PERIOD+2)return Double.NaN;
        List<XausSpotFeed.Candle> bars=new ArrayList<>(candles);
        validateBars(bars);
        // Exclude the final candle: the feed may still be updating its OHLC range.
        return atrBefore(bars,bars.size()-1);
    }

    private static double atrBefore(List<XausSpotFeed.Candle> bars,int candidateIndex) {
        double sum=0;
        for(int i=candidateIndex-ATR_PERIOD;i<candidateIndex;i++) {
            XausSpotFeed.Candle current=bars.get(i);
            double previousClose=bars.get(i-1).close;
            double tr=Math.max(current.high-current.low,
                Math.max(Math.abs(current.high-previousClose),Math.abs(current.low-previousClose)));
            sum+=tr;
        }
        return sum/ATR_PERIOD;
    }

    private static void validateBars(List<XausSpotFeed.Candle> bars) {
        long previous=Long.MIN_VALUE;
        for(int i=0;i<bars.size();i++) {
            XausSpotFeed.Candle b=bars.get(i);
            if(b==null) throw new IllegalArgumentException("شمعة OHLC مفقودة");
            // The feed may append one still-forming candle at the tail; it is
            // validated structurally but never used as a candidate or outcome.
            boolean finalFormingBar=i==bars.size()-1 && !b.fullOhlc;
            if( (!b.fullOhlc&&!finalFormingBar) || !finite(b.open)||!finite(b.high)||!finite(b.low)
                    ||!finite(b.close)||b.open<=0||b.low<=0||b.high<b.low
                    ||b.high<Math.max(b.open,b.close)||b.low>Math.min(b.open,b.close)
                    ||b.timestamp<=previous)
                throw new IllegalArgumentException("بيانات OHLC غير مكتملة أو غير مرتبة زمنياً");
            previous=b.timestamp;
        }
    }


    private static boolean isContiguous(List<XausSpotFeed.Candle> bars,int start,int end,long seconds) {
        if(start<0||end>=bars.size()||end<=start)return false;
        for(int i=start+1;i<=end;i++)
            if(bars.get(i).timestamp-bars.get(i-1).timestamp!=seconds)return false;
        return true;
    }
    private static long timeframeSeconds(String tf) {
        switch(tf) {
            case "M1":return 60L; case "M5":return 300L; case "M15":return 900L;
            case "M30":return 1800L; case "H1":return 3600L; case "H4":return 14400L;
            case "D1":return 86400L; default:throw new IllegalArgumentException("إطار غير مدعوم");
        }
    }

    private static boolean validTimeframe(String tf) {
        return "M1".equals(tf)||"M5".equals(tf)||"M15".equals(tf)||"M30".equals(tf)
            ||"H1".equals(tf)||"H4".equals(tf)||"D1".equals(tf);
    }
    private static boolean finite(double v){return !Double.isNaN(v)&&!Double.isInfinite(v);}
    private PendingOrderShadowSimulator(){}
}
