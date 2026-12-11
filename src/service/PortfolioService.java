package service;

import db.DatabaseService;
import enums.Permission;
import model.Fund;
import model.Investor;
import model.Portfolio;

import java.util.List;

/**
 * PortfolioService — builds and displays portfolio snapshots from MySQL data.
 */
public class PortfolioService {

    private final DatabaseService    db;
    private final TransactionService txnService;
    private final AsyncTaskRunner    taskRunner;
    private final AuthService        auth;

    public PortfolioService(DatabaseService db, TransactionService txnService) {
        this(db, txnService, new AsyncTaskRunner(), new AuthService(db));
    }

    public PortfolioService(DatabaseService db, TransactionService txnService, AsyncTaskRunner taskRunner) {
        this(db, txnService, taskRunner, new AuthService(db));
    }

    public PortfolioService(DatabaseService db, TransactionService txnService, AsyncTaskRunner taskRunner, AuthService auth) {
        this.db         = db;
        this.txnService = txnService;
        this.taskRunner = taskRunner;
        this.auth       = auth;
    }

    public Portfolio buildPortfolio(String investorId) {
        auth.requireInvestorAccess(investorId);
        if (db.getInvestorById(investorId) == null)
            throw new IllegalArgumentException("Investor not found: " + investorId);

        String portfolioId = "PF-" + investorId;
        Portfolio portfolio = new Portfolio(portfolioId, investorId);

        for (Fund fund : db.getAllFunds()) {
            double units = txnService.getTotalUnitsHeld(investorId, fund.getFundId());
            if (units <= 0) continue;

            double invested = txnService.getTotalInvested(investorId, fund.getFundId());
            Portfolio.Holding holding = portfolio.getOrCreateHolding(fund.getFundId(), fund.getFundName());
            holding.addUnits(units, 0, invested);
            holding.setCurrentNAV(fund.getCurrentNAV());
        }

        portfolio.setLastUpdated(java.time.LocalDate.now().toString());
        return portfolio;
    }

    public void printPortfolio(String investorId) {
        Portfolio p = buildPortfolio(investorId);
        System.out.println("=======================================================");
        System.out.println("  PORTFOLIO SNAPSHOT — Investor: " + investorId);
        System.out.println("=======================================================");
        System.out.println(p);
        System.out.println("=======================================================");
    }

    public void printDiversification(String investorId) {
        Portfolio p = buildPortfolio(investorId);
        double total = p.getTotalCurrentValue();

        System.out.println("=======================================");
        System.out.println("  DIVERSIFICATION — Investor: " + investorId);
        System.out.println("=======================================");

        for (Portfolio.Holding h : p.getHoldings()) {
            Fund fund = db.getFundById(h.getFundId());
            double pct = total > 0 ? (h.getCurrentValue() / total) * 100 : 0;
            System.out.printf("  %-25s [%-6s] %5.1f%%%n",
                    h.getFundName(),
                    fund != null ? fund.getFundType() : "?",
                    pct);
        }

        System.out.printf("%n  Total Portfolio Value: ₹%,.2f%n", total);
        System.out.println("=======================================");
    }

    public void printAllPortfoliosConcurrently() {
        auth.requirePermission(Permission.VIEW_ALL_REPORTS);
        long start = System.currentTimeMillis();
        List<Investor> investors = db.getAllInvestors();
        List<AsyncTaskRunner.TaskResult<Investor, Portfolio>> results =
                taskRunner.runAll(investors, inv -> buildPortfolio(inv.getInvestorId()));

        System.out.println("\n  === FULL PORTFOLIO REPORT — ALL INVESTORS (PARALLEL) ===");
        for (AsyncTaskRunner.TaskResult<Investor, Portfolio> res : results) {
            if (res.isSuccess()) {
                System.out.printf("  [%s | %dms]%n", res.threadName(), res.durationMs());
                System.out.println("=======================================================");
                System.out.println("  PORTFOLIO SNAPSHOT — Investor: " + res.input().getInvestorId());
                System.out.println("=======================================================");
                System.out.println(res.output());
                System.out.println("=======================================================");
            } else {
                System.out.println("  Failed portfolio for " + res.input().getInvestorId() + ": " + res.error().getMessage());
            }
        }
        System.out.printf("  Built %d portfolios concurrently in %d ms.%n",
                investors.size(), System.currentTimeMillis() - start);
    }
}
