package com.goldainuclear.app;

/** Builds informational pending scenarios only after the matching historical type gate passes. */
final class PendingOrderPlanFactory {
    static PendingOrderPlan create(PendingOrderPlan.Type type,
            PendingOrderShadowSimulator.Stats stats,double currentPrice,double atr,
            long nowMillis,String entryReason,String invalidationReason) {
        return create(type,stats,currentPrice,currentPrice,atr,nowMillis,entryReason,invalidationReason);
    }

    /** Anchors BUY scenarios to Ask and SELL scenarios to Bid; mid remains display-only. */
    static PendingOrderPlan create(PendingOrderPlan.Type type,
            PendingOrderShadowSimulator.Stats stats,double bid,double ask,double atr,
            long nowMillis,String entryReason,String invalidationReason) {
        double currentPrice=type!=null&&PendingOrderPlan.isBuy(type)?ask:bid;
        if(type==null||stats==null||stats.type!=type
                ||!PendingOrderShadowSimulator.strategyKey(type,"M15",1).equals(stats.strategyId))
            throw new IllegalArgumentException("معايرة M15 مستقلة مطابقة مطلوبة");
        PendingOrderCalibration.Result calibration=PendingOrderCalibration.evaluate(stats);
        if(!calibration.eligible())
            throw new IllegalArgumentException("المعايرة التاريخية لم تجتز بوابة 80%");
        if(!finite(currentPrice)||currentPrice<=0||!finite(atr)||atr<=0)
            throw new IllegalArgumentException("السعر أو ATR غير صالح");
        double triggerDistance=PendingOrderShadowSimulator.TRIGGER_ATR*atr;
        double risk=PendingOrderShadowSimulator.STOP_ATR*atr;
        double trigger,stop,invalidationPrice;
        double[] targets=new double[6];
        if(PendingOrderPlan.isBuy(type)) {
            trigger=(type==PendingOrderPlan.Type.BUY_LIMIT)?currentPrice-triggerDistance:currentPrice+triggerDistance;
            stop=trigger-risk;
            invalidationPrice=type==PendingOrderPlan.Type.BUY_STOP?currentPrice-0.5*atr:stop;
            for(int i=0;i<6;i++)targets[i]=trigger+risk*(i+1);
        } else {
            trigger=(type==PendingOrderPlan.Type.SELL_LIMIT)?currentPrice+triggerDistance:currentPrice-triggerDistance;
            stop=trigger+risk;
            invalidationPrice=type==PendingOrderPlan.Type.SELL_STOP?currentPrice+0.5*atr:stop;
            for(int i=0;i<6;i++)targets[i]=trigger-risk*(i+1);
        }
        return new PendingOrderPlan(type,calibration,trigger,stop,invalidationPrice,
            targets[0],targets[1],targets[2],targets[3],targets[4],targets[5],
            nowMillis,nowMillis+15L*60L*1000L,entryReason,invalidationReason);
    }
    private static boolean finite(double v){return !Double.isNaN(v)&&!Double.isInfinite(v);}
    private PendingOrderPlanFactory(){}
}
