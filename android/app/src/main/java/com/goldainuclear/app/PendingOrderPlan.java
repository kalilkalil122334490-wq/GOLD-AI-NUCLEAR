package com.goldainuclear.app;

/**
 * Validated, informational pending-order scenario. Never sends an order to MT5.
 * Each order type must have its own calibrated outcome sample; market-entry
 * statistics must not be reused for limit/stop entries.
 */
public final class PendingOrderPlan {
    public enum Type { BUY_LIMIT, SELL_LIMIT, BUY_STOP, SELL_STOP }
    public enum Status { PENDING, ACTIVATED, CANCELLED, EXPIRED }

    public final Type type;
    public final String strategyId;
    public final double trigger, stop, tp1, tp2, tp3, tp4, tp5, tp6;
    public final double estimatedWinProbability, wilsonLowerBound;
    public final int completedSamples;
    public final long issuedAtMillis, expiresAtMillis;
    public final String entryReason, invalidationReason;
    private Status status = Status.PENDING;

    public PendingOrderPlan(Type type, String strategyId,
            double trigger, double stop,
            double tp1, double tp2, double tp3, double tp4, double tp5, double tp6,
            double estimatedWinProbability, double wilsonLowerBound, int completedSamples,
            long issuedAtMillis, long expiresAtMillis,
            String entryReason, String invalidationReason) {
        if (type == null || strategyId == null || strategyId.trim().isEmpty())
            throw new IllegalArgumentException("نوع الأمر ومعرف الاستراتيجية مطلوبان");
        if (!finite(trigger) || trigger <= 0 || !finite(stop) || stop <= 0)
            throw new IllegalArgumentException("سعر التفعيل ووقف الخسارة غير صالحين");
        double[] targets = {tp1,tp2,tp3,tp4,tp5,tp6};
        for (double target : targets) if (!finite(target) || target <= 0)
            throw new IllegalArgumentException("يجب توفير ستة أهداف صالحة");
        boolean buy = isBuy(type);
        if (buy ? !(stop < trigger && trigger < tp1 && tp1 < tp2 && tp2 < tp3 && tp3 < tp4 && tp4 < tp5 && tp5 < tp6)
                : !(stop > trigger && trigger > tp1 && tp1 > tp2 && tp2 > tp3 && tp3 > tp4 && tp4 > tp5 && tp5 > tp6))
            throw new IllegalArgumentException("ترتيب الوقف والتفعيل والأهداف لا يطابق نوع الأمر");
        if (!finite(estimatedWinProbability) || estimatedWinProbability < 0 || estimatedWinProbability > 1
                || !finite(wilsonLowerBound) || wilsonLowerBound < 0 || wilsonLowerBound > 1
                || completedSamples < 0)
            throw new IllegalArgumentException("بيانات الاحتمال غير صالحة");
        if (issuedAtMillis <= 0 || expiresAtMillis <= issuedAtMillis)
            throw new IllegalArgumentException("مدة صلاحية الأمر غير صالحة");
        if (entryReason == null || entryReason.trim().isEmpty()
                || invalidationReason == null || invalidationReason.trim().isEmpty())
            throw new IllegalArgumentException("سبب الدخول وشرط الإلغاء مطلوبان");
        this.type=type; this.strategyId=strategyId; this.trigger=trigger; this.stop=stop;
        this.tp1=tp1; this.tp2=tp2; this.tp3=tp3; this.tp4=tp4; this.tp5=tp5; this.tp6=tp6;
        this.estimatedWinProbability=estimatedWinProbability; this.wilsonLowerBound=wilsonLowerBound;
        this.completedSamples=completedSamples; this.issuedAtMillis=issuedAtMillis;
        this.expiresAtMillis=expiresAtMillis; this.entryReason=entryReason;
        this.invalidationReason=invalidationReason;
    }

    public boolean passesProbabilityGate() {
        return completedSamples >= 50 && estimatedWinProbability >= 0.80 && wilsonLowerBound >= 0.80;
    }

    public synchronized Status getStatus() { return status; }

    /** Updates only the local scenario state; it does not execute or modify broker orders. */
    public synchronized Status evaluate(double marketPrice, long nowMillis) {
        if (status != Status.PENDING) return status;
        if (nowMillis >= expiresAtMillis) return status=Status.EXPIRED;
        if (!finite(marketPrice) || marketPrice <= 0) return status;
        boolean buy = isBuy(type);
        // A plan is invalidated if price crosses the protective invalidation level before activation.
        boolean invalidated = buy ? marketPrice <= stop : marketPrice >= stop;
        if (invalidated) return status=Status.CANCELLED;
        boolean reached;
        switch(type) {
            case BUY_LIMIT: reached=marketPrice <= trigger; break;
            case SELL_LIMIT: reached=marketPrice >= trigger; break;
            case BUY_STOP: reached=marketPrice >= trigger; break;
            case SELL_STOP: reached=marketPrice <= trigger; break;
            default: reached=false;
        }
        if (reached) status=passesProbabilityGate()?Status.ACTIVATED:Status.CANCELLED;
        return status;
    }

    public static boolean isBuy(Type type) {
        return type == Type.BUY_LIMIT || type == Type.BUY_STOP;
    }
    private static boolean finite(double v) { return !Double.isNaN(v) && !Double.isInfinite(v); }
}
