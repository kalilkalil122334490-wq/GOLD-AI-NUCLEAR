package com.goldainuclear.app;

import java.util.List;

/** Builds informational pending scenarios only after matching market-structure history passes. */
final class PendingOrderPlanFactory {
    /** Mid-price-only legacy creation is deliberately disabled: structure and quote sides are required. */
    static PendingOrderPlan create(PendingOrderPlan.Type type,
            PendingOrderShadowSimulator.Stats stats,double currentPrice,double atr,
            long nowMillis,String entryReason,String invalidationReason) {
        throw new IllegalArgumentException("شموع OHLC المكتملة وBid/Ask مطلوبة لبناء أمر معلّق من بنية السوق");
    }

    static PendingOrderPlan create(PendingOrderPlan.Type type,
            PendingOrderShadowSimulator.Stats stats,List<XausSpotFeed.Candle> candles,
            double bid,double ask,double atr,long nowMillis,
            String entryReason,String invalidationReason) {
        if(type==null||stats==null||stats.type!=type
                ||!PendingOrderShadowSimulator.strategyKey(type,"M15",1).equals(stats.strategyId))
            throw new IllegalArgumentException("معايرة M15 مستقلة مطابقة مطلوبة");
        PendingOrderCalibration.Result calibration=PendingOrderCalibration.evaluate(stats);
        if(!calibration.eligible())
            throw new IllegalArgumentException("المعايرة التاريخية لم تجتز بوابة 80%");
        if(!finite(bid)||!finite(ask)||bid<=0||ask<bid||!finite(atr)||atr<=0)
            throw new IllegalArgumentException("سعر Bid/Ask أو ATR غير صالح");
        int endIndex=candles==null?-1:candles.size()-2; // exclude the still-forming tail candle
        double reference=PendingOrderPlan.isBuy(type)?ask:bid;
        PendingMarketStructure.Setup setup=PendingMarketStructure.find(
            candles,endIndex,type,reference,atr);
        if(setup==null)
            throw new IllegalArgumentException("لا يوجد دعم ومقاومة/قمة وقاع مؤكدان قريبان بما يكفي؛ لا تصدر خطة");
        double[] targets=new double[6];
        for(int i=0;i<targets.length;i++)targets[i]=setup.target(i+1,PendingOrderPlan.isBuy(type));
        return new PendingOrderPlan(type,calibration,setup.trigger,setup.stop,setup.invalidation,
            targets[0],targets[1],targets[2],targets[3],targets[4],targets[5],
            nowMillis,nowMillis+15L*60L*1000L,entryReason,invalidationReason);
    }
    private static boolean finite(double v){return !Double.isNaN(v)&&!Double.isInfinite(v);}
    private PendingOrderPlanFactory(){}
}
