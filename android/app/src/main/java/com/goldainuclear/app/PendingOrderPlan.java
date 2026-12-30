package com.goldainuclear.app;

/**
 * Validated, informational pending-order scenario. Never sends an order to MT5.
 * Construction requires a separately calibrated history for the exact pending type.
 */
public final class PendingOrderPlan {
    public enum Type { BUY_LIMIT, SELL_LIMIT, BUY_STOP, SELL_STOP }
    public enum Status { PENDING, ACTIVATED, COMPLETED, CANCELLED, EXPIRED }

    public final Type type;
    public final String strategyId;
    public final double trigger, stop, invalidationPrice, tp1, tp2, tp3, tp4, tp5, tp6;
    public final double estimatedWinProbability, wilsonLowerBound;
    public final int completedSamples;
    public final long issuedAtMillis, expiresAtMillis;
    public final String entryReason, invalidationReason;
    private Status status = Status.PENDING;

    public PendingOrderPlan(Type type, PendingOrderCalibration.Result calibration,
            double trigger, double stop,
            double tp1, double tp2, double tp3, double tp4, double tp5, double tp6,
            long issuedAtMillis, long expiresAtMillis,
            String entryReason, String invalidationReason) {
        this(type,calibration,trigger,stop,Double.NaN,tp1,tp2,tp3,tp4,tp5,tp6,
            issuedAtMillis,expiresAtMillis,entryReason,invalidationReason);
    }

    public PendingOrderPlan(Type type, PendingOrderCalibration.Result calibration,
            double trigger, double stop, double invalidationPrice,
            double tp1, double tp2, double tp3, double tp4, double tp5, double tp6,
            long issuedAtMillis, long expiresAtMillis,
            String entryReason, String invalidationReason) {
        if(type==null || calibration==null || calibration.type!=type
                || !calibration.strategyId.equals(PendingOrderCalibration.strategyKey(type)))
            throw new IllegalArgumentException("معايرة مستقلة مطابقة لنوع الأمر مطلوبة");
        if(!calibration.eligible())
            throw new IllegalArgumentException("لم تجتز نتائج هذا النوع بوابة النجاح 80% وفاصل الثقة");
        if(!finite(trigger)||trigger<=0||!finite(stop)||stop<=0)
            throw new IllegalArgumentException("سعر التفعيل ووقف الخسارة غير صالحين");
        double[] targets={tp1,tp2,tp3,tp4,tp5,tp6};
        for(double target:targets) if(!finite(target)||target<=0)
            throw new IllegalArgumentException("يجب توفير ستة أهداف صالحة");
        boolean buy=isBuy(type);
        if(type==Type.BUY_STOP && finite(invalidationPrice) && !(invalidationPrice<trigger))
            throw new IllegalArgumentException("مستوى إبطال BUY STOP يجب أن يكون أسفل التفعيل");
        if(type==Type.SELL_STOP && finite(invalidationPrice) && !(invalidationPrice>trigger))
            throw new IllegalArgumentException("مستوى إبطال SELL STOP يجب أن يكون أعلى التفعيل");
        if(buy ? !(stop<trigger&&trigger<tp1&&tp1<tp2&&tp2<tp3&&tp3<tp4&&tp4<tp5&&tp5<tp6)
               : !(stop>trigger&&trigger>tp1&&tp1>tp2&&tp2>tp3&&tp3>tp4&&tp4>tp5&&tp5>tp6))
            throw new IllegalArgumentException("ترتيب الوقف والتفعيل والأهداف لا يطابق نوع الأمر");
        if(issuedAtMillis<=0||expiresAtMillis<=issuedAtMillis)
            throw new IllegalArgumentException("مدة صلاحية الأمر غير صالحة");
        if(entryReason==null||entryReason.trim().isEmpty()
                ||invalidationReason==null||invalidationReason.trim().isEmpty())
            throw new IllegalArgumentException("سبب الدخول وشرط الإلغاء مطلوبان");
        this.type=type;this.strategyId=calibration.strategyId;this.trigger=trigger;this.stop=stop;this.invalidationPrice=invalidationPrice;
        this.tp1=tp1;this.tp2=tp2;this.tp3=tp3;this.tp4=tp4;this.tp5=tp5;this.tp6=tp6;
        this.estimatedWinProbability=calibration.probability.winRate;
        this.wilsonLowerBound=calibration.probability.lowerBound;
        this.completedSamples=calibration.probability.samples;
        this.issuedAtMillis=issuedAtMillis;this.expiresAtMillis=expiresAtMillis;
        this.entryReason=entryReason;this.invalidationReason=invalidationReason;
    }

    public boolean passesProbabilityGate() {
        return completedSamples>=TradeWinProbabilityGate.MINIMUM_SAMPLES
            && estimatedWinProbability>=TradeWinProbabilityGate.REQUIRED_LOWER_BOUND
            && wilsonLowerBound>=TradeWinProbabilityGate.REQUIRED_LOWER_BOUND;
    }

    public synchronized Status getStatus(){return status;}

    /** Updates only local scenario state; it never executes or modifies broker orders. */
    public synchronized Status evaluate(double marketPrice,long nowMillis) {
        return evaluate(marketPrice,marketPrice,nowMillis);
    }

    /** Evaluate pending fills on the executable side and invalidation on the exit side. */
    public synchronized Status evaluate(double bid,double ask,long nowMillis) {
        if(status!=Status.PENDING)return status;
        if(nowMillis>=expiresAtMillis)return status=Status.EXPIRED;
        if(!finite(bid)||!finite(ask)||bid<=0||ask<bid)return status;
        double buyExit=bid, sellExit=ask;
        double buyEntry=ask, sellEntry=bid;
        // A pending scenario can be invalidated before fill; no broker order is sent.
        if(type==Type.BUY_LIMIT && buyExit<=stop)return status=Status.CANCELLED;
        if(type==Type.SELL_LIMIT && sellExit>=stop)return status=Status.CANCELLED;
        if(type==Type.BUY_STOP && finite(invalidationPrice) && buyExit<=invalidationPrice)return status=Status.CANCELLED;
        if(type==Type.SELL_STOP && finite(invalidationPrice) && sellExit>=invalidationPrice)return status=Status.CANCELLED;
        boolean reached;
        switch(type) {
            case BUY_LIMIT: reached=buyEntry<=trigger;break;
            case SELL_LIMIT: reached=sellEntry>=trigger;break;
            case BUY_STOP: reached=buyEntry>=trigger;break;
            case SELL_STOP: reached=sellEntry<=trigger;break;
            default: reached=false;
        }
        if(reached)status=passesProbabilityGate()?Status.ACTIVATED:Status.CANCELLED;
        return status;
    }

    public static boolean isBuy(Type type){return type==Type.BUY_LIMIT||type==Type.BUY_STOP;}
    private static boolean finite(double v){return !Double.isNaN(v)&&!Double.isInfinite(v);}
}
