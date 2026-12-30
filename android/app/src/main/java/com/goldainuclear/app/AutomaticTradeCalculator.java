package com.goldainuclear.app;

/**
 * Deterministic XAUUSD trade calculator.
 *
 * All broker contract values must be supplied from verified XM account/symbol
 * specifications. This class intentionally refuses to guess them.
 */
public final class AutomaticTradeCalculator {
    private AutomaticTradeCalculator() {}

    public static final class ContractSpec {
        public final double contractSize;
        public final double tickSize;
        public final double tickValuePerLot;
        public final double minLot;
        public final double maxLot;
        public final double lotStep;
        public final double marginRate;

        public ContractSpec(double contractSize, double tickSize,
                            double tickValuePerLot, double minLot,
                            double maxLot, double lotStep, double marginRate) {
            this.contractSize = contractSize;
            this.tickSize = tickSize;
            this.tickValuePerLot = tickValuePerLot;
            this.minLot = minLot;
            this.maxLot = maxLot;
            this.lotStep = lotStep;
            this.marginRate = marginRate;
        }

        public boolean isValid() {
            return positive(contractSize) && positive(tickSize)
                    && positive(tickValuePerLot) && positive(minLot)
                    && positive(maxLot) && positive(lotStep)
                    && maxLot >= minLot && marginRate > 0 && marginRate <= 1;
        }
    }

    public static final class Input {
        public final boolean isBuy;
        public final double equity;
        public final double riskPercent;
        public final double entry;
        public final double stop;
        public final double target1;
        public final double target2;
        public final double target3, target4, target5, target6;
        public final double spread;
        public final double conversionToAccountCurrency;
        public final ContractSpec spec;

        public Input(boolean isBuy, double equity, double riskPercent,
                     double entry, double stop, double target1, double target2,
                     double target3, double spread,
                     double conversionToAccountCurrency, ContractSpec spec) {
            this(isBuy,equity,riskPercent,entry,stop,target1,target2,target3,
                 isBuy?target3+(target3-target2):target3-(target3-target2),
                 isBuy?target3+2*(target3-target2):target3-2*(target3-target2),
                 isBuy?target3+3*(target3-target2):target3-3*(target3-target2),
                 spread,conversionToAccountCurrency,spec);
        }

        public Input(boolean isBuy,double equity,double riskPercent,double entry,double stop,
                     double target1,double target2,double target3,double target4,double target5,double target6,
                     double spread,double conversionToAccountCurrency,ContractSpec spec) {
            this.isBuy = isBuy;
            this.equity = equity;
            this.riskPercent = riskPercent;
            this.entry = entry;
            this.stop = stop;
            this.target1 = target1;
            this.target2 = target2;
            this.target3 = target3;
            this.target4 = target4; this.target5 = target5; this.target6 = target6;
            this.spread = spread;
            this.conversionToAccountCurrency = conversionToAccountCurrency;
            this.spec = spec;
        }
    }

    public static final class Result {
        public final boolean available;
        public final String reason;
        public final double riskCash, lots, stopLossCash, totalRiskCash;
        public final double target1Profit, target2Profit, target3Profit, target4Profit, target5Profit, target6Profit;
        public final double rewardRisk1, rewardRisk2, rewardRisk3, rewardRisk4, rewardRisk5, rewardRisk6, spreadCost, estimatedMargin;

        private Result(boolean available, String reason, double riskCash, double lots,
                       double stopLossCash, double totalRiskCash, double p1, double p2, double p3, double p4, double p5, double p6,
                       double rr1, double rr2, double rr3, double rr4, double rr5, double rr6, double spreadCost,
                       double margin) {
            this.available=available; this.reason=reason; this.riskCash=riskCash;
            this.lots=lots; this.stopLossCash=stopLossCash; this.totalRiskCash=totalRiskCash; this.target1Profit=p1;
            this.target2Profit=p2; this.target3Profit=p3; this.target4Profit=p4; this.target5Profit=p5; this.target6Profit=p6;
            this.rewardRisk1=rr1; this.rewardRisk2=rr2; this.rewardRisk3=rr3;
            this.rewardRisk4=rr4; this.rewardRisk5=rr5; this.rewardRisk6=rr6; this.spreadCost=spreadCost;
            this.estimatedMargin=margin;
        }

        static Result unavailable(String why) {
            return new Result(false, why, Double.NaN, Double.NaN, Double.NaN, Double.NaN,
                    Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN,
                    Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN);
        }
    }

    public static Result calculate(Input in) {
        if (in == null || in.spec == null || !in.spec.isValid())
            return Result.unavailable("غير متاح — يلزم التحقق من مواصفات XM");
        if (!positive(in.equity) || !positive(in.riskPercent)
                || in.riskPercent > 100 || !positive(in.entry)
                || !positive(in.stop) || !positive(in.conversionToAccountCurrency)
                || !finite(in.spread) || in.spread < 0)
            return Result.unavailable("مدخلات الحساب أو السعر غير صالحة");
        double stopDistance = in.isBuy ? in.entry - in.stop : in.stop - in.entry;
        if (!positive(stopDistance))
            return Result.unavailable("مسافة وقف الخسارة غير صالحة");
        if (!validTarget(in.isBuy, in.entry, in.target1)
                || !validTarget(in.isBuy, in.entry, in.target2)
                || !validTarget(in.isBuy, in.entry, in.target3)
                || !validTarget(in.isBuy,in.entry,in.target4) || !validTarget(in.isBuy,in.entry,in.target5)
                || !validTarget(in.isBuy,in.entry,in.target6)
                || (in.isBuy ? !(in.target1<in.target2&&in.target2<in.target3&&in.target3<in.target4&&in.target4<in.target5&&in.target5<in.target6)
                             : !(in.target1>in.target2&&in.target2>in.target3&&in.target3>in.target4&&in.target4>in.target5&&in.target5>in.target6)))
            return Result.unavailable("يجب أن تقع الأهداف في اتجاه الصفقة");
        ContractSpec s = in.spec;
        double cashRisk = in.equity * in.riskPercent / 100.0;
        double stopLossPerLot = (stopDistance / s.tickSize) * s.tickValuePerLot
                * in.conversionToAccountCurrency;
        double spreadPerLot = (in.spread / s.tickSize) * s.tickValuePerLot
                * in.conversionToAccountCurrency;
        // Include spread in position sizing to avoid silently exceeding the cash-risk budget.
        double lossPerLot = stopLossPerLot + spreadPerLot;
        if (!positive(lossPerLot)) return Result.unavailable("تعذر حساب قيمة المخاطرة");
        double rawLots = cashRisk / lossPerLot;
        double lots = Math.floor((rawLots + 1e-10) / s.lotStep) * s.lotStep;
        lots = Math.min(lots, s.maxLot);
        if (lots + 1e-10 < s.minLot)
            return Result.unavailable("حجم العقد المحسوب أقل من الحد الأدنى لدى XM");
        lots = round(lots, 8);
        double stopLossCash = stopLossPerLot * lots;
        double spreadCost = spreadPerLot * lots;
        double totalRiskCash = stopLossCash + spreadCost;
        double p1 = profit(in, in.target1, lots);
        double p2 = profit(in, in.target2, lots);
        double p3 = profit(in, in.target3, lots);
        double p4=profit(in,in.target4,lots), p5=profit(in,in.target5,lots), p6=profit(in,in.target6,lots);
        double margin = in.entry * s.contractSize * lots * s.marginRate
                * in.conversionToAccountCurrency;
        return new Result(true, "تم الحساب باستخدام مواصفات عقد مُدخلة/متحقق منها",
                cashRisk,lots,stopLossCash,totalRiskCash,p1,p2,p3,p4,p5,p6,
                p1/totalRiskCash,p2/totalRiskCash,p3/totalRiskCash,p4/totalRiskCash,p5/totalRiskCash,p6/totalRiskCash,spreadCost,margin);
    }

    private static double profit(Input in, double target, double lots) {
        double distance = in.isBuy ? target-in.entry : in.entry-target;
        double amount = (distance/in.spec.tickSize)*in.spec.tickValuePerLot
                * lots * in.conversionToAccountCurrency;
        return amount;
    }
    private static boolean validTarget(boolean buy, double entry, double target) {
        return positive(target) && (buy ? target > entry : target < entry);
    }
    private static boolean positive(double x) { return finite(x) && x > 0; }
    private static boolean finite(double x) { return !Double.isNaN(x) && !Double.isInfinite(x); }
    private static double round(double x, int places) {
        double p=Math.pow(10, places); return Math.round(x*p)/p;
    }
}
