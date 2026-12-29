package com.goldainuclear.app;

/**
 * Conservative live-outcome gate. Only completed, same-version strategy outcomes
 * where TP1 was reached before SL are wins; SL first are losses. Expired and
 * ambiguous candles are excluded. Analyst votes are never interpreted as win odds.
 */
final class TradeWinProbabilityGate {
    static final String STRATEGY_KEY = "XAUUSD:M1-M5-M15:ATR1.5:TP1-R1:15m:v1";
    static final int MINIMUM_SAMPLES = 50;
    static final double REQUIRED_LOWER_BOUND = 0.80;
    static final double Z_95 = 1.96;

    static final class Result {
        final boolean eligible;
        final int samples;
        final double winRate, lowerBound;
        final String winRateText, lowerBoundText;
        Result(boolean eligible,int samples,double winRate,double lowerBound) {
            this.eligible=eligible;this.samples=samples;this.winRate=winRate;this.lowerBound=lowerBound;
            this.winRateText=samples==0?"غير متاح":Math.round(winRate*100)+"%";
            this.lowerBoundText=samples==0?"غير متاح":Math.round(lowerBound*100)+"%";
        }
    }

    static Result evaluate(int wins,int losses) {
        if(wins<0||losses<0)throw new IllegalArgumentException("outcomes cannot be negative");
        int total=wins+losses;
        if(total==0)return new Result(false,0,0,0);
        double rate=(double)wins/total;
        double lower=wilsonLowerBound(wins,total,Z_95);
        return new Result(total>=MINIMUM_SAMPLES && lower>=REQUIRED_LOWER_BOUND,total,rate,lower);
    }

    static double wilsonLowerBound(int wins,int total,double z) {
        if(total<=0||wins<0||wins>total||z<=0)throw new IllegalArgumentException("invalid binomial sample");
        double p=(double)wins/total,z2=z*z;
        double denominator=1+z2/total;
        double center=p+z2/(2*total);
        double margin=z*Math.sqrt((p*(1-p)+z2/(4*total))/total);
        return Math.max(0,(center-margin)/denominator);
    }
    private TradeWinProbabilityGate(){}
}
