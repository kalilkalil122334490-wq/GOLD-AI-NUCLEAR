package com.goldainuclear.app;

import static org.junit.Assert.*;
import org.junit.Test;

public class PendingOrderPlanTest {
    private PendingOrderPlan plan(PendingOrderPlan.Type type, int samples, double lower) {
        boolean buy=PendingOrderPlan.isBuy(type);
        double trigger=2000, stop=buy?1990:2010;
        return new PendingOrderPlan(type,"XAUUSD:"+type+":v1",trigger,stop,
            buy?2010:1990,buy?2020:1980,buy?2030:1970,
            buy?2040:1960,buy?2050:1950,buy?2060:1940,
            0.85,lower,samples,1000,100000,"تفعيل بعد كسر/ارتداد المستوى المؤكد",
            "إلغاء إذا وصل السعر إلى وقف الإبطال قبل التفعيل");
    }

    @Test public void eachPendingTypeActivatesOnlyAtItsOwnTriggerDirection() {
        assertEquals(PendingOrderPlan.Status.PENDING,plan(PendingOrderPlan.Type.BUY_LIMIT,60,0.82).evaluate(2005,2000));
        assertEquals(PendingOrderPlan.Status.ACTIVATED,plan(PendingOrderPlan.Type.BUY_LIMIT,60,0.82).evaluate(1999,2000));

        assertEquals(PendingOrderPlan.Status.ACTIVATED,plan(PendingOrderPlan.Type.SELL_LIMIT,60,0.82).evaluate(2001,2000));
        assertEquals(PendingOrderPlan.Status.ACTIVATED,plan(PendingOrderPlan.Type.BUY_STOP,60,0.82).evaluate(2001,2000));
        assertEquals(PendingOrderPlan.Status.ACTIVATED,plan(PendingOrderPlan.Type.SELL_STOP,60,0.82).evaluate(1999,2000));
    }

    @Test public void refusesActivationWithoutFiftySamplesAndWilsonLowerBound() {
        PendingOrderPlan p=plan(PendingOrderPlan.Type.BUY_STOP,49,0.90);
        assertFalse(p.passesProbabilityGate());
        assertEquals(PendingOrderPlan.Status.CANCELLED,p.evaluate(2001,2000));
    }

    @Test public void cancelsWhenInvalidationIsTouchedBeforeActivation() {
        PendingOrderPlan p=plan(PendingOrderPlan.Type.BUY_LIMIT,60,0.82);
        assertEquals(PendingOrderPlan.Status.CANCELLED,p.evaluate(1989,2000));
    }

    @Test public void expiresAtItsDeadline() {
        PendingOrderPlan p=plan(PendingOrderPlan.Type.SELL_STOP,60,0.82);
        assertEquals(PendingOrderPlan.Status.EXPIRED,p.evaluate(2005,100000));
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsMisorderedBuyTargets() {
        new PendingOrderPlan(PendingOrderPlan.Type.BUY_LIMIT,"bad",2000,1990,
            2010,2030,2020,2040,2050,2060,0.9,0.85,60,1000,100000,"سبب","إلغاء");
    }

    @Test public void completedPlanCannotBeReactivated() {
        PendingOrderPlan p=plan(PendingOrderPlan.Type.BUY_STOP,60,0.82);
        assertEquals(PendingOrderPlan.Status.ACTIVATED,p.evaluate(2001,2000));
        assertEquals(PendingOrderPlan.Status.ACTIVATED,p.evaluate(1990,3000));
    }
}
