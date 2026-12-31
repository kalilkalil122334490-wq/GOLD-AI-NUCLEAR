package com.goldainuclear.app;

import static org.junit.Assert.*;
import org.junit.Test;

/** Regression coverage for the activated-plan stop/target lifecycle. */
public class PendingPlanOutcomeTrackerTest {
    private static final double[] BUY={101,102,103,104,105,106};
    private static final double STOP=99;

    @Test public void stopBeforeTp1RecordsOneLossAndCompletes() {
        PendingPlanOutcomeTracker.Result r=PendingPlanOutcomeTracker.evaluate(true,98,STOP,BUY,0,"OPEN");
        assertTrue(r.changed); assertTrue(r.completed);
        assertEquals("STOP_LOSS_HIT",r.outcome);
        assertEquals(1,r.lossIncrement); assertEquals(0,r.winIncrement);
    }

    @Test public void tp1ThenStopClosesRemainderWithoutSecondLoss() {
        PendingPlanOutcomeTracker.Result tp=PendingPlanOutcomeTracker.evaluate(true,101.2,STOP,BUY,0,"OPEN");
        assertEquals("TP1_HIT",tp.outcome); assertEquals(1,tp.highestTarget);
        assertEquals(1,tp.winIncrement);
        PendingPlanOutcomeTracker.Result stop=PendingPlanOutcomeTracker.evaluate(true,98,STOP,BUY,tp.highestTarget,tp.outcome);
        assertTrue(stop.completed); assertEquals("TP1_THEN_STOP",stop.outcome);
        assertEquals(0,stop.lossIncrement); assertEquals(0,stop.winIncrement);
    }

    @Test public void tp2ThenStopPreservesHighestReachedTarget() {
        PendingPlanOutcomeTracker.Result tp=PendingPlanOutcomeTracker.evaluate(true,102.2,STOP,BUY,0,"OPEN");
        assertEquals(2,tp.highestTarget); assertEquals(1,tp.winIncrement);
        PendingPlanOutcomeTracker.Result stop=PendingPlanOutcomeTracker.evaluate(true,98,STOP,BUY,tp.highestTarget,tp.outcome);
        assertTrue(stop.completed); assertEquals("TP2_THEN_STOP",stop.outcome);
        assertEquals(2,stop.highestTarget); assertEquals(0,stop.lossIncrement);
    }

    @Test public void tp6CompletesPlan() {
        PendingPlanOutcomeTracker.Result r=PendingPlanOutcomeTracker.evaluate(true,106.2,STOP,BUY,0,"OPEN");
        assertTrue(r.completed); assertEquals(6,r.highestTarget);
        assertEquals("TP6_HIT",r.outcome); assertEquals(1,r.winIncrement);
    }

    @Test public void sellDirectionUsesMirroredStopAndTargets() {
        double[] targets={99,98,97,96,95,94};
        PendingPlanOutcomeTracker.Result r=PendingPlanOutcomeTracker.evaluate(false,97.5,101,targets,0,"OPEN");
        assertEquals(2,r.highestTarget); assertEquals(1,r.winIncrement);
    }

    @Test public void rejectsTargetsOnWrongSideOrOutOfOrder() {
        try {
            PendingPlanOutcomeTracker.evaluate(true,100,99,new double[]{101,102,104,103,105,106},0,"OPEN");
            fail("out-of-order targets must be rejected");
        } catch (IllegalArgumentException expected) { }
        try {
            PendingPlanOutcomeTracker.evaluate(false,100,101,new double[]{99,98,97,96,95,96},0,"OPEN");
            fail("sell targets must descend");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void rejectsNonPositiveMarketPrices() {
        try {
            PendingPlanOutcomeTracker.evaluate(true,0,99,BUY,0,"OPEN");
            fail("non-positive price must be rejected");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void completedOutcomeDoesNotCountTwice() {
        PendingPlanOutcomeTracker.Result r=PendingPlanOutcomeTracker.evaluate(true,98,STOP,BUY,0,"STOP_LOSS_HIT");
        assertFalse(r.changed); assertEquals(0,r.lossIncrement);
    }
}
