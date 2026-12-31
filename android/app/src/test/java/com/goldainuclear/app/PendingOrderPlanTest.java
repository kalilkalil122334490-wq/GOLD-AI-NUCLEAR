package com.goldainuclear.app;

import static org.junit.Assert.*;
import org.junit.Test;

public class PendingOrderPlanTest {
    private PendingOrderPlan plan(PendingOrderPlan.Type type) {
        PendingOrderCalibration.Result calibration=PendingOrderCalibration.evaluate(type,60,0);
        boolean buy=PendingOrderPlan.isBuy(type);
        double trigger=2000,stop=buy?1990:2010;
        return new PendingOrderPlan(type,calibration,trigger,stop,
            buy?2010:1990,buy?2020:1980,buy?2030:1970,
            buy?2040:1960,buy?2050:1950,buy?2060:1940,
            1000,100000,"تفعيل بعد كسر/ارتداد المستوى المؤكد",
            "إلغاء إذا وصل السعر إلى وقف الإبطال قبل التفعيل");
    }

    @Test public void everyPendingTypeUsesItsOwnCalibrationKey() {
        java.util.Set<String> keys=new java.util.HashSet<>();
        for(PendingOrderPlan.Type type:PendingOrderPlan.Type.values())
            keys.add(PendingOrderCalibration.strategyKey(type));
        assertEquals(4,keys.size());
    }

    @Test public void eachPendingTypeActivatesOnlyAtItsOwnTriggerDirection() {
        assertEquals(PendingOrderPlan.Status.PENDING,plan(PendingOrderPlan.Type.BUY_LIMIT).evaluate(2005,2000));
        assertEquals(PendingOrderPlan.Status.ACTIVATED,plan(PendingOrderPlan.Type.BUY_LIMIT).evaluate(1999,2000));
        assertEquals(PendingOrderPlan.Status.ACTIVATED,plan(PendingOrderPlan.Type.SELL_LIMIT).evaluate(2001,2000));
        assertEquals(PendingOrderPlan.Status.ACTIVATED,plan(PendingOrderPlan.Type.BUY_STOP).evaluate(2001,2000));
        assertEquals(PendingOrderPlan.Status.ACTIVATED,plan(PendingOrderPlan.Type.SELL_STOP).evaluate(1999,2000));
    }

    @Test public void buyPendingOrdersTriggerOnAskAndSellPendingOrdersOnBid() {
        assertEquals(PendingOrderPlan.Status.PENDING,
            plan(PendingOrderPlan.Type.BUY_LIMIT).evaluate(1999.8,2000.2,2000));
        assertEquals(PendingOrderPlan.Status.ACTIVATED,
            plan(PendingOrderPlan.Type.BUY_LIMIT).evaluate(1999.7,1999.9,2000));
        assertEquals(PendingOrderPlan.Status.PENDING,
            plan(PendingOrderPlan.Type.SELL_LIMIT).evaluate(1999.8,2000.2,2000));
        assertEquals(PendingOrderPlan.Status.ACTIVATED,
            plan(PendingOrderPlan.Type.SELL_LIMIT).evaluate(2000.1,2000.3,2000));
        assertEquals(PendingOrderPlan.Status.ACTIVATED,
            plan(PendingOrderPlan.Type.BUY_STOP).evaluate(2000.0,2000.1,2000));
        assertEquals(PendingOrderPlan.Status.ACTIVATED,
            plan(PendingOrderPlan.Type.SELL_STOP).evaluate(1999.9,2000.0,2000));
    }

    @Test public void invalidBidAskCannotActivatePendingOrder() {
        assertEquals(PendingOrderPlan.Status.PENDING,
            plan(PendingOrderPlan.Type.BUY_STOP).evaluate(2001.0,2000.0,2000));
    }

    @Test public void insufficientTypeSpecificHistoryCannotCreatePlan() {
        PendingOrderCalibration.Result calibration=PendingOrderCalibration.evaluate(PendingOrderPlan.Type.BUY_STOP,49,0);
        assertFalse(calibration.eligible());
        try {
            new PendingOrderPlan(PendingOrderPlan.Type.BUY_STOP,calibration,2000,1990,
                2010,2020,2030,2040,2050,2060,1000,100000,"سبب","إلغاء");
            fail("plan must be rejected before calibration passes");
        } catch(IllegalArgumentException expected) { }
    }

    @Test public void poorWilsonBoundCannotCreatePlanEvenWithFiftySamples() {
        PendingOrderCalibration.Result calibration=PendingOrderCalibration.evaluate(PendingOrderPlan.Type.SELL_LIMIT,40,10);
        assertFalse(calibration.eligible());
    }

    @Test public void cancelsWhenInvalidationIsTouchedBeforeActivation() {
        assertEquals(PendingOrderPlan.Status.CANCELLED,plan(PendingOrderPlan.Type.BUY_LIMIT).evaluate(1989,2000));
    }


    @Test public void stopOrdersAreNotCancelledByDormantStopBeforeTrigger() {
        assertEquals(PendingOrderPlan.Status.PENDING,
            plan(PendingOrderPlan.Type.BUY_STOP).evaluate(1990,2000));
        assertEquals(PendingOrderPlan.Status.PENDING,
            plan(PendingOrderPlan.Type.SELL_STOP).evaluate(2010,2000));
    }


    @Test public void buyStopAndSellStopHaveExplicitPreTriggerInvalidation() {
        PendingOrderCalibration.Result buyCal=PendingOrderCalibration.evaluate(PendingOrderPlan.Type.BUY_STOP,60,0);
        PendingOrderPlan buy=new PendingOrderPlan(PendingOrderPlan.Type.BUY_STOP,buyCal,
            2000,1990,1995,2010,2020,2030,2040,2050,2060,
            1000,100000,"سبب","إبطال أسفل البنية");
        assertEquals(PendingOrderPlan.Status.PENDING,buy.evaluate(1996,2000));
        assertEquals(PendingOrderPlan.Status.CANCELLED,buy.evaluate(1995,2001));

        PendingOrderCalibration.Result sellCal=PendingOrderCalibration.evaluate(PendingOrderPlan.Type.SELL_STOP,60,0);
        PendingOrderPlan sell=new PendingOrderPlan(PendingOrderPlan.Type.SELL_STOP,sellCal,
            2000,2010,2005,1990,1980,1970,1960,1950,1940,
            1000,100000,"سبب","إبطال أعلى البنية");
        assertEquals(PendingOrderPlan.Status.PENDING,sell.evaluate(2004,2000));
        assertEquals(PendingOrderPlan.Status.CANCELLED,sell.evaluate(2005,2001));
    }

    @Test public void sellLimitInvalidatesIfPricePassesStopBeforeFill() {
        assertEquals(PendingOrderPlan.Status.CANCELLED,
            plan(PendingOrderPlan.Type.SELL_LIMIT).evaluate(2011,2000));
    }

    @Test public void expiresAtItsDeadline() {
        assertEquals(PendingOrderPlan.Status.EXPIRED,plan(PendingOrderPlan.Type.SELL_STOP).evaluate(2005,100000));
    }

    @Test public void activatedPlanRemainsActiveAfterPendingEntryExpiry() {
        PendingOrderPlan p=plan(PendingOrderPlan.Type.BUY_STOP);
        assertEquals(PendingOrderPlan.Status.ACTIVATED,p.evaluate(2001,2000));
        // Expiry limits how long an unfilled entry can wait, not the lifetime
        // of a position that has already activated.
        assertEquals(PendingOrderPlan.Status.ACTIVATED,p.evaluate(2005,200000));
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsMisorderedBuyTargets() {
        new PendingOrderPlan(PendingOrderPlan.Type.BUY_LIMIT,
            PendingOrderCalibration.evaluate(PendingOrderPlan.Type.BUY_LIMIT,60,0),
            2000,1990,2010,2030,2020,2040,2050,2060,1000,100000,"سبب","إلغاء");
    }

    @Test public void completedPlanCannotBeReactivated() {
        PendingOrderPlan p=plan(PendingOrderPlan.Type.BUY_STOP);
        assertEquals(PendingOrderPlan.Status.ACTIVATED,p.evaluate(2001,2000));
        assertEquals(PendingOrderPlan.Status.ACTIVATED,p.evaluate(1990,3000));
    }
}
