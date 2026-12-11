package service;

import db.DatabaseService;
import enums.FundType;
import enums.Permission;
import enums.RebalanceAction;
import model.Fund;
import model.Investor;
import model.RiskProfile;

import java.util.ArrayList;
import java.util.List;

/**
 * RebalancingService — checks portfolio allocation vs. risk profile from MySQL.
 */
public class RebalancingService {

    private final DatabaseService    db;
    private final TransactionService txnService;
    private final AsyncTaskRunner    taskRunner;
    private final AuthService        auth;

    public RebalancingService(DatabaseService db, TransactionService txnService) {
        this(db, txnService, new AsyncTaskRunner(), new AuthService(db));
    }

    public RebalancingService(DatabaseService db, TransactionService txnService, AsyncTaskRunner taskRunner) {
        this(db, txnService, taskRunner, new AuthService(db));
    }

    public RebalancingService(DatabaseService db, TransactionService txnService, AsyncTaskRunner taskRunner, AuthService auth) {
        this.db         = db;
        this.txnService = txnService;
        this.taskRunner = taskRunner;
        this.auth       = auth;
    }

    public static class RebalanceSuggestion {
        public final String          fundId;
        public final String          fundName;
        public final double          currentPercent;
        public final double          targetPercent;
        public final double          deviation;
        public final RebalanceAction action;
        public final String          reason;

        public RebalanceSuggestion(String fundId, String fundName,
                                   double currentPercent, double targetPercent,
                                   RebalanceAction action, String reason) {
            this.fundId          = fundId;
            this.fundName        = fundName;
            this.currentPercent  = currentPercent;
            this.targetPercent   = targetPercent;
            this.deviation       = currentPercent - targetPercent;
            this.action          = action;
            this.reason          = reason;
        }

        @Override
        public String toString() {
            return String.format("  %-10s %-25s | Current: %5.1f%% | Target: %5.1f%% | Dev: %+5.1f%% | %-4s — %s",
                    fundId, fundName, currentPercent, targetPercent, deviation, action, reason);
        }
    }

    public List<RebalanceSuggestion> analysePortfolio(String investorId) {
        auth.requireInvestorAccess(investorId);
        Investor investor = db.getInvestorById(investorId);
        if (investor == null)
            throw new IllegalArgumentException("Investor not found: " + investorId);

        RiskProfile rp = investor.getRiskProfile();
        if (rp == null)
            throw new IllegalStateException("No risk profile set for investor: " + investorId);

        double totalEquityValue = 0, totalDebtValue = 0, totalValue = 0;
        for (Fund fund : db.getAllFunds()) {
            double units = txnService.getTotalUnitsHeld(investorId, fund.getFundId());
            if (units <= 0) continue;
            double value = units * fund.getCurrentNAV();
            totalValue += value;
            if (fund.getFundType() == FundType.EQUITY || fund.getFundType() == FundType.HYBRID) {
                totalEquityValue += value;
            } else {
                totalDebtValue += value;
            }
        }

        List<RebalanceSuggestion> suggestions = new ArrayList<>();
        if (totalValue == 0) {
            System.out.println("No holdings found for investor: " + investorId);
            return suggestions;
        }

        double currentEquityPct = (totalEquityValue / totalValue) * 100;
        double currentDebtPct   = (totalDebtValue   / totalValue) * 100;
        double targetEquityPct  = rp.getEquityPercent();
        double targetDebtPct    = rp.getDebtPercent();
        double threshold        = 5.0;

        RebalanceAction equityAction;
        String equityReason;
        if (currentEquityPct > targetEquityPct + threshold) {
            equityAction = RebalanceAction.SELL;
            equityReason = "Over-allocated in equity by " + String.format("%.1f", currentEquityPct - targetEquityPct) + "%";
        } else if (currentEquityPct < targetEquityPct - threshold) {
            equityAction = RebalanceAction.BUY;
            equityReason = "Under-allocated in equity by " + String.format("%.1f", targetEquityPct - currentEquityPct) + "%";
        } else {
            equityAction = RebalanceAction.HOLD;
            equityReason = "Within acceptable range (±5%)";
        }
        suggestions.add(new RebalanceSuggestion("EQUITY", "Equity Funds",
                currentEquityPct, targetEquityPct, equityAction, equityReason));

        RebalanceAction debtAction;
        String debtReason;
        if (currentDebtPct > targetDebtPct + threshold) {
            debtAction = RebalanceAction.SELL;
            debtReason = "Over-allocated in debt by " + String.format("%.1f", currentDebtPct - targetDebtPct) + "%";
        } else if (currentDebtPct < targetDebtPct - threshold) {
            debtAction = RebalanceAction.BUY;
            debtReason = "Under-allocated in debt by " + String.format("%.1f", targetDebtPct - currentDebtPct) + "%";
        } else {
            debtAction = RebalanceAction.HOLD;
            debtReason = "Within acceptable range (±5%)";
        }
        suggestions.add(new RebalanceSuggestion("DEBT", "Debt Funds",
                currentDebtPct, targetDebtPct, debtAction, debtReason));

        return suggestions;
    }

    public void printRebalanceReport(String investorId) {
        List<RebalanceSuggestion> suggestions = analysePortfolio(investorId);
        System.out.println("=======================================================");
        System.out.println("  PORTFOLIO REBALANCING REPORT — Investor: " + investorId);
        System.out.println("=======================================================");
        for (RebalanceSuggestion s : suggestions) System.out.println(s);
        System.out.println("=======================================================");
    }

    public void printAllRebalanceReportsConcurrently() {
        auth.requirePermission(Permission.VIEW_ALL_REPORTS);
        long start = System.currentTimeMillis();
        List<Investor> investors = db.getAllInvestors();
        List<AsyncTaskRunner.TaskResult<Investor, List<RebalanceSuggestion>>> results =
                taskRunner.runAll(investors, inv -> analysePortfolio(inv.getInvestorId()));

        System.out.println("\n  === PORTFOLIO REBALANCING — ALL INVESTORS (PARALLEL) ===");
        for (AsyncTaskRunner.TaskResult<Investor, List<RebalanceSuggestion>> res : results) {
            if (res.isSuccess()) {
                System.out.printf("  [%s | %dms]%n", res.threadName(), res.durationMs());
                System.out.println("=======================================================");
                System.out.println("  PORTFOLIO REBALANCING REPORT — Investor: " + res.input().getInvestorId());
                System.out.println("=======================================================");
                for (RebalanceSuggestion s : res.output()) System.out.println(s);
                System.out.println("=======================================================");
            } else {
                System.out.println("  Skipped " + res.input().getInvestorId() + ": " + res.error().getMessage());
            }
        }
        System.out.printf("  Analysed %d portfolios concurrently in %d ms.%n",
                investors.size(), System.currentTimeMillis() - start);
    }
}
