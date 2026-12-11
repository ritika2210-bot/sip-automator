package service;

import db.DatabaseService;
import enums.FundType;
import enums.Permission;
import enums.RiskLevel;
import model.Fund;
import model.NAVHistory;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * FundService — CRUD and NAV operations on Fund records via MySQL.
 */
public class FundService {

    private final DatabaseService db;
    private final AsyncTaskRunner taskRunner;
    private final AuthService     auth;
    private final ConcurrentHashMap<String, Object> fundLocks = new ConcurrentHashMap<>();

    public FundService(DatabaseService db) {
        this(db, new AsyncTaskRunner(), new AuthService(db));
    }

    public FundService(DatabaseService db, AsyncTaskRunner taskRunner) {
        this(db, taskRunner, new AuthService(db));
    }

    public FundService(DatabaseService db, AsyncTaskRunner taskRunner, AuthService auth) {
        this.db = db;
        this.taskRunner = taskRunner;
        this.auth = auth;
    }

    public Fund addFund(Fund fund) {
        auth.requirePermission(Permission.MANAGE_FUNDS);
        if (fund.getFundName() == null || fund.getFundName().isBlank())
            throw new IllegalArgumentException("Fund name cannot be empty.");
        if (fund.getCurrentNAV() <= 0)
            throw new IllegalArgumentException("NAV must be positive.");
        db.insertFund(fund);
        System.out.println("Fund added: " + fund);
        return fund;
    }

    public Fund getFundById(String fundId) {
        auth.requirePermission(Permission.VIEW_FUNDS);
        Fund fund = db.getFundById(fundId);
        if (fund == null) throw new IllegalArgumentException("Fund not found: " + fundId);
        return fund;
    }

    public List<Fund> getAllActiveFunds() {
        auth.requirePermission(Permission.VIEW_FUNDS);
        return db.getAllFunds().stream().filter(Fund::isActive).toList();
    }

    public List<Fund> getFundsByType(FundType type) {
        auth.requirePermission(Permission.VIEW_FUNDS);
        return db.getAllFunds().stream()
                 .filter(f -> f.isActive() && f.getFundType() == type)
                 .toList();
    }

    public List<Fund> getFundsByRisk(RiskLevel risk) {
        auth.requirePermission(Permission.VIEW_FUNDS);
        return db.getAllFunds().stream()
                 .filter(f -> f.isActive() && f.getRiskLevel() == risk)
                 .toList();
    }

    public Fund updateNAV(String fundId, double newNAV, String date) {
        auth.requirePermission(Permission.MANAGE_FUNDS);
        Fund fund = executeNAVUpdate(fundId, newNAV, date);
        System.out.println("NAV updated: " + fund);
        return fund;
    }

    private Fund executeNAVUpdate(String fundId, double newNAV, String date) {
        auth.requirePermission(Permission.MANAGE_FUNDS);
        if (newNAV <= 0) throw new IllegalArgumentException("NAV must be positive.");
        Object lock = fundLocks.computeIfAbsent(fundId, k -> new Object());
        synchronized (lock) {
            Fund fund = getFundById(fundId);
            fund.setCurrentNAV(newNAV);

            String navId = db.nextNAVId();
            NAVHistory navHist = new NAVHistory(navId, fundId, date, newNAV);
            db.updateFundNAV(fundId, newNAV, navHist);
            return fund;
        }
    }

    /**
     * Concurrently update NAVs for multiple funds on the worker pool.
     */
    public void updateNAVsConcurrently(Map<String, Double> navUpdates, String date) {
        auth.requirePermission(Permission.MANAGE_FUNDS);
        long start = System.currentTimeMillis();
        List<Map.Entry<String, Double>> entries = List.copyOf(navUpdates.entrySet());
        List<AsyncTaskRunner.TaskResult<Map.Entry<String, Double>, Fund>> results =
                taskRunner.runAll(entries, e -> executeNAVUpdate(e.getKey(), e.getValue(), date));

        int ok = 0;
        for (AsyncTaskRunner.TaskResult<Map.Entry<String, Double>, Fund> r : results) {
            if (r.isSuccess()) {
                ok++;
                System.out.printf("  [%s | %dms] %s -> NAV ₹%.2f%n",
                        r.threadName(), r.durationMs(), r.output().getFundId(), r.output().getCurrentNAV());
            } else {
                System.out.printf("  [%s | %dms] Failed %s: %s%n",
                        r.threadName(), r.durationMs(), r.input().getKey(), r.error().getMessage());
            }
        }
        System.out.printf("Updated %d/%d fund NAVs concurrently in %d ms.%n",
                ok, entries.size(), System.currentTimeMillis() - start);
    }

    /**
     * Simulate a live daily market tick (+/-2% NAV movement) across all active funds concurrently.
     */
    public void simulateMarketNAVTickConcurrently(String date) {
        auth.requirePermission(Permission.MANAGE_FUNDS);
        List<Fund> funds = getAllActiveFunds();
        Map<String, Double> updates = new ConcurrentHashMap<>();
        for (Fund f : funds) {
            double pctChange = ThreadLocalRandom.current().nextDouble(-0.02, 0.025);
            double newNav = Math.max(1.0, Math.round(f.getCurrentNAV() * (1.0 + pctChange) * 100.0) / 100.0);
            updates.put(f.getFundId(), newNav);
        }
        System.out.println("\nSimulating concurrent NAV market refresh for " + funds.size() + " funds (" + date + ")...");
        updateNAVsConcurrently(updates, date);
    }

    public List<NAVHistory> getNAVHistory(String fundId) {
        auth.requirePermission(Permission.VIEW_FUNDS);
        return db.getNAVByFund(fundId);
    }

    public void deactivateFund(String fundId) {
        auth.requirePermission(Permission.MANAGE_FUNDS);
        getFundById(fundId);
        db.deactivateFund(fundId);
        System.out.println("Fund deactivated: " + fundId);
    }

    public void deleteFund(String fundId) {
        auth.requirePermission(Permission.MANAGE_FUNDS);
        getFundById(fundId);
        if (db.deleteFund(fundId)) {
            System.out.println("Fund deleted from MySQL: " + fundId);
        } else {
            System.out.println("Could not delete fund: " + fundId);
        }
    }

    public void printFundDetails(String fundId) {
        Fund f = getFundById(fundId);
        System.out.println("=======================================");
        System.out.println("  FUND DETAILS");
        System.out.println("=======================================");
        System.out.println("  " + f);
        System.out.println("  Inception : " + f.getInceptionDate());
        if (f.getFundManager() != null)
            System.out.println("  Manager   : " + f.getFundManager());
        System.out.println("  Active    : " + (f.isActive() ? "Yes" : "No"));
        System.out.println("=======================================");
    }

    public void listAllFunds() {
        System.out.println("=======================================");
        System.out.println("  AVAILABLE FUNDS");
        System.out.println("=======================================");
        for (Fund f : getAllActiveFunds()) {
            System.out.println("  " + f);
        }
        System.out.println("=======================================");
    }
}
