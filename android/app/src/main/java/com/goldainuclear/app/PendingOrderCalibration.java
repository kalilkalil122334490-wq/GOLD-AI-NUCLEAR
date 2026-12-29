package com.goldainuclear.app;

/**
 * Independent historical calibration for each pending-order type.
 * Never reuses market-entry statistics or another pending type's outcomes.
 */
final class PendingOrderCalibration {
    static final class Result {
        final PendingOrderPlan.Type type;
        final String strategyId;
        final int wins, losses;
        final TradeWinProbabilityGate.Result probability;

        private Result(PendingOrderPlan.Type type, int wins, int losses) {
            this.type=type;
            this.strategyId=strategyKey(type);
            this.wins=wins;
            this.losses=losses;
            this.probability=TradeWinProbabilityGate.evaluate(wins,losses);
        }

        boolean eligible() { return probability.eligible; }
    }

    static Result evaluate(PendingOrderPlan.Type type, int wins, int losses) {
        if(type==null) throw new IllegalArgumentException("pending type is required");
        return new Result(type,wins,losses);
    }

    static Result evaluate(PendingOrderShadowSimulator.Stats stats) {
        if(stats==null) throw new IllegalArgumentException("shadow stats required");
        if(!strategyKey(stats.type).equals(stats.strategyId))
            throw new IllegalArgumentException("strategy calibration identity mismatch");
        return new Result(stats.type,stats.wins,stats.losses);
    }

    static String strategyKey(PendingOrderPlan.Type type) {
        if(type==null) throw new IllegalArgumentException("pending type is required");
        return PendingOrderShadowSimulator.strategyKey(type,"M15",1);
    }

    private PendingOrderCalibration() {}
}
