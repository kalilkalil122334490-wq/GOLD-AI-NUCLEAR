package com.goldainuclear.app;

/** Pure lifecycle transition rules for an activated analytical pending plan. */
final class PendingPlanOutcomeTracker {
    static final class Result {
        final boolean changed, completed;
        final int highestTarget, winIncrement, lossIncrement;
        final String outcome;
        Result(boolean changed,boolean completed,int highestTarget,int winIncrement,
               int lossIncrement,String outcome) {
            this.changed=changed; this.completed=completed; this.highestTarget=highestTarget;
            this.winIncrement=winIncrement; this.lossIncrement=lossIncrement; this.outcome=outcome;
        }
    }
    static Result evaluate(boolean buy,double price,double stop,double[] targets,
                           int highestTarget,String outcome) {
        if(!finite(price)||price<=0||!finite(stop)||stop<=0||targets==null||targets.length!=6
                ||highestTarget<0||highestTarget>6||outcome==null)
            throw new IllegalArgumentException("invalid pending outcome state");
        double previous=buy?stop:stop;
        for(double target:targets) {
            if(!finite(target)||target<=0
                    ||(buy?target<=previous:target>=previous))
                throw new IllegalArgumentException("targets must be positive and ordered beyond stop");
            previous=target;
        }
        if(highestTarget==6 || "STOP_LOSS_HIT".equals(outcome)||outcome.endsWith("_THEN_STOP")
                ||"TP6_HIT".equals(outcome)) return unchanged(highestTarget,outcome);
        boolean stopped=buy?price<=stop:price>=stop;
        if(stopped) {
            if(highestTarget==0 && "OPEN".equals(outcome))
                return new Result(true,true,0,0,1,"STOP_LOSS_HIT");
            if(highestTarget>0)
                return new Result(true,true,highestTarget,0,0,"TP"+highestTarget+"_THEN_STOP");
            return new Result(true,true,highestTarget,0,0,outcome);
        }
        int reached=highestTarget;
        for(int i=0;i<targets.length;i++) {
            boolean hit=buy?price>=targets[i]:price<=targets[i];
            if(hit) reached=i+1;
        }
        if(reached<=highestTarget)return unchanged(highestTarget,outcome);
        boolean first=highestTarget==0, complete=reached>=6;
        String nextOutcome=complete?"TP6_HIT":(first?"TP1_HIT":outcome);
        return new Result(true,complete,reached,first?1:0,0,nextOutcome);
    }
    private static Result unchanged(int highestTarget,String outcome) {
        return new Result(false,false,highestTarget,0,0,outcome);
    }
    private static boolean finite(double v){return !Double.isNaN(v)&&!Double.isInfinite(v);}
    private PendingPlanOutcomeTracker(){}
}