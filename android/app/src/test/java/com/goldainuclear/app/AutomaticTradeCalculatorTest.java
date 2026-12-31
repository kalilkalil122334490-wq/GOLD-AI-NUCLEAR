package com.goldainuclear.app;

import static org.junit.Assert.*;
import org.junit.Test;

public class AutomaticTradeCalculatorTest {
    private AutomaticTradeCalculator.ContractSpec spec() {
        return new AutomaticTradeCalculator.ContractSpec(100, 0.01, 1, 0.01, 100, 0.01, 0.01);
    }

    @Test public void calculatesSixOrderedBuyTargets() {
        AutomaticTradeCalculator.Input in = new AutomaticTradeCalculator.Input(
            true, 1000, 1, 2000, 1990,
            2010, 2020, 2030, 2040, 2050, 2060,
            0, 1, spec());
        AutomaticTradeCalculator.Result r = AutomaticTradeCalculator.calculate(in);
        assertTrue(r.reason, r.available);
        assertEquals(0.01, r.lots, 1e-9);
        assertEquals(10, r.target1Profit, 1e-8);
        assertEquals(60, r.target6Profit, 1e-8);
        assertEquals(6.0, r.rewardRisk6, 1e-8);
    }

    @Test public void calculatesSixOrderedSellTargets() {
        AutomaticTradeCalculator.Input in = new AutomaticTradeCalculator.Input(
            false, 1000, 1, 2000, 2010,
            1990, 1980, 1970, 1960, 1950, 1940,
            0, 1, spec());
        AutomaticTradeCalculator.Result r = AutomaticTradeCalculator.calculate(in);
        assertTrue(r.reason, r.available);
        assertEquals(10, r.target1Profit, 1e-8);
        assertEquals(60, r.target6Profit, 1e-8);
    }

    @Test public void rejectsTargetsOutOfOrder() {
        AutomaticTradeCalculator.Input in = new AutomaticTradeCalculator.Input(
            true, 1000, 1, 2000, 1990,
            2010, 2030, 2020, 2040, 2050, 2060,
            0, 1, spec());
        AutomaticTradeCalculator.Result r = AutomaticTradeCalculator.calculate(in);
        assertFalse(r.available);
    }

    @Test public void spreadIsIncludedInPositionSizingAndTotalRisk() {
        AutomaticTradeCalculator.Input in = new AutomaticTradeCalculator.Input(
            true, 10000, 1, 2000, 1990,
            2010, 2020, 2030, 2040, 2050, 2060,
            0.1, 1, spec());
        AutomaticTradeCalculator.Result r = AutomaticTradeCalculator.calculate(in);
        assertTrue(r.reason, r.available);
        assertEquals(0.09, r.lots, 1e-9);
        assertEquals(r.stopLossCash + r.spreadCost, r.totalRiskCash, 1e-8);
        assertTrue(r.totalRiskCash <= r.riskCash + 1e-8);
    }

    @Test public void zeroSpreadKeepsTotalRiskEqualToStopLossRisk() {
        AutomaticTradeCalculator.Input in = new AutomaticTradeCalculator.Input(
            true, 10000, 1, 2000, 1990,
            2010, 2020, 2030, 2040, 2050, 2060,
            0, 1, spec());
        AutomaticTradeCalculator.Result r = AutomaticTradeCalculator.calculate(in);
        assertTrue(r.reason, r.available);
        assertEquals(r.stopLossCash, r.totalRiskCash, 1e-8);
        assertEquals(100, r.totalRiskCash, 1e-8);
    }

    @Test public void refusesUnknownBrokerContract() {
        AutomaticTradeCalculator.Input in = new AutomaticTradeCalculator.Input(
            true, 1000, 1, 2000, 1990,
            2010, 2020, 2030, 2040, 2050, 2060,
            0, 1, null);
        assertFalse(AutomaticTradeCalculator.calculate(in).available);
    }
}
