package service;

import db.DatabaseService;
import enums.Permission;
import model.CapitalGain;
import model.Investor;

import java.util.List;

/**
 * TaxService — computes and reports capital gain taxes from MySQL.
 */
public class TaxService {

    public record TaxSummary(String investorId, String name, double stcg, double ltcg, double totalGain, double taxOwed) {}

    private final DatabaseService db;
    private final AsyncTaskRunner taskRunner;
    private final AuthService     auth;

    public TaxService(DatabaseService db) {
        this(db, new AsyncTaskRunner(), new AuthService(db));
    }

    public TaxService(DatabaseService db, AsyncTaskRunner taskRunner) {
        this(db, taskRunner, new AuthService(db));
    }

    public TaxService(DatabaseService db, AsyncTaskRunner taskRunner, AuthService auth) {
        this.db = db;
        this.taskRunner = taskRunner;
        this.auth = auth;
    }

    public double getTotalTaxLiability(String investorId) {
        auth.requireInvestorAccess(investorId);
        return db.getCapitalGainsByInvestor(investorId)
                 .stream()
                 .mapToDouble(CapitalGain::getTaxAmount)
                 .sum();
    }

    public double getTotalGain(String investorId) {
        auth.requireInvestorAccess(investorId);
        return db.getCapitalGainsByInvestor(investorId)
                 .stream()
                 .mapToDouble(CapitalGain::getGainAmount)
                 .sum();
    }

    public double getSTCGAmount(String investorId) {
        auth.requireInvestorAccess(investorId);
        return db.getCapitalGainsByInvestor(investorId).stream()
                 .filter(cg -> cg.getGainType().name().equals("STCG"))
                 .mapToDouble(CapitalGain::getGainAmount).sum();
    }

    public double getLTCGAmount(String investorId) {
        auth.requireInvestorAccess(investorId);
        return db.getCapitalGainsByInvestor(investorId).stream()
                 .filter(cg -> cg.getGainType().name().equals("LTCG"))
                 .mapToDouble(CapitalGain::getGainAmount).sum();
    }

    public void printTaxReport(String investorId) {
        auth.requireInvestorAccess(investorId);
        List<CapitalGain> gains = db.getCapitalGainsByInvestor(investorId);

        System.out.println("=======================================================");
        System.out.println("  CAPITAL GAINS TAX REPORT — Investor: " + investorId);
        System.out.println("=======================================================");

        if (gains.isEmpty()) {
            System.out.println("  No redemptions/gains recorded.");
        } else {
            System.out.println("  GAIN DETAILS:");
            for (CapitalGain cg : gains) {
                System.out.println("    " + cg);
            }
            System.out.println();
            System.out.printf("  STCG Total       : ₹%,.2f%n", getSTCGAmount(investorId));
            System.out.printf("  LTCG Total       : ₹%,.2f%n", getLTCGAmount(investorId));
            System.out.printf("  Total Gains      : ₹%,.2f%n", getTotalGain(investorId));
            System.out.printf("  Total Tax Owed   : ₹%,.2f%n", getTotalTaxLiability(investorId));
        }

        System.out.println();
        System.out.println("  TAX REFERENCE:");
        System.out.println("  Equity STCG  : 20%  (held < 1 year)");
        System.out.println("  Equity LTCG  : 12.5% above ₹1.25L (held >= 1 year)");
        System.out.println("  Debt STCG    : 30%  (held < 3 years)");
        System.out.println("  Debt LTCG    : 20%  (held >= 3 years, with indexation)");
        System.out.println("=======================================================");
    }

    public TaxSummary computeSummary(Investor inv) {
        auth.requireInvestorAccess(inv.getInvestorId());
        String id = inv.getInvestorId();
        List<CapitalGain> gains = db.getCapitalGainsByInvestor(id);
        double stcg = gains.stream().filter(cg -> "STCG".equals(cg.getGainType().name())).mapToDouble(CapitalGain::getGainAmount).sum();
        double ltcg = gains.stream().filter(cg -> "LTCG".equals(cg.getGainType().name())).mapToDouble(CapitalGain::getGainAmount).sum();
        double totalGain = gains.stream().mapToDouble(CapitalGain::getGainAmount).sum();
        double taxOwed = gains.stream().mapToDouble(CapitalGain::getTaxAmount).sum();
        return new TaxSummary(id, inv.getName(), stcg, ltcg, totalGain, taxOwed);
    }

    public void printAllTaxSummariesConcurrently() {
        auth.requirePermission(Permission.VIEW_ALL_REPORTS);
        long start = System.currentTimeMillis();
        List<Investor> investors = db.getAllInvestors();
        List<AsyncTaskRunner.TaskResult<Investor, TaxSummary>> results =
                taskRunner.runAll(investors, this::computeSummary);

        System.out.println("\n  === TAX SUMMARY — ALL INVESTORS (PARALLEL) ===");
        System.out.printf("  %-10s %-20s %12s %12s %12s %-14s%n",
                "ID", "Name", "Total Gain", "Tax Owed", "LTCG", "Worker");
        System.out.println("  " + "-".repeat(86));
        for (AsyncTaskRunner.TaskResult<Investor, TaxSummary> res : results) {
            if (res.isSuccess()) {
                TaxSummary s = res.output();
                System.out.printf("  %-10s %-20s %12.2f %12.2f %12.2f %-14s%n",
                        s.investorId(), s.name(), s.totalGain(), s.taxOwed(), s.ltcg(), res.threadName());
            } else {
                System.out.printf("  %-10s Error: %s%n", res.input().getInvestorId(), res.error().getMessage());
            }
        }
        System.out.printf("  Computed %d tax summaries concurrently in %d ms.%n",
                investors.size(), System.currentTimeMillis() - start);
    }
}
