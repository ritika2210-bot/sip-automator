package service;

import db.DatabaseService;
import enums.Permission;
import enums.SIPStatus;
import enums.TransactionType;
import model.Fund;
import model.SIP;
import model.Transaction;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SIPService — create, manage, delete, and process SIP installments via MySQL.
 */
public class SIPService {

    private final DatabaseService    db;
    private final TransactionService txnService;
    private final AsyncTaskRunner    taskRunner;
    private final AuthService        auth;
    private final ConcurrentHashMap<String, Object> sipLocks = new ConcurrentHashMap<>();

    public SIPService(DatabaseService db, TransactionService txnService) {
        this(db, txnService, new AsyncTaskRunner(), new AuthService(db));
    }

    public SIPService(DatabaseService db, TransactionService txnService, AsyncTaskRunner taskRunner) {
        this(db, txnService, taskRunner, new AuthService(db));
    }

    public SIPService(DatabaseService db, TransactionService txnService, AsyncTaskRunner taskRunner, AuthService auth) {
        this.db         = db;
        this.txnService = txnService;
        this.taskRunner = taskRunner;
        this.auth       = auth;
    }

    public SIP createSIP(String investorId, String fundId,
                         double monthlyAmount, int sipDay,
                         String startDate, String endDate, int totalInstallments) {
        auth.requireInvestorAccess(investorId);

        if (db.getInvestorById(investorId) == null)
            throw new IllegalArgumentException("Investor not found: " + investorId);
        Fund fund = db.getFundById(fundId);
        if (fund == null)
            throw new IllegalArgumentException("Fund not found: " + fundId);
        if (monthlyAmount < 500)
            throw new IllegalArgumentException("Minimum SIP amount is ₹500.");
        if (sipDay < 1 || sipDay > 28)
            throw new IllegalArgumentException("SIP day must be between 1 and 28.");

        String sipId = db.nextSIPId();
        SIP sip = new SIP(sipId, investorId, fundId,
                          monthlyAmount, sipDay, startDate, endDate, totalInstallments);
        db.insertSIP(sip);
        System.out.println("SIP created: " + sip);
        return sip;
    }

    public Transaction processInstallment(String sipId, String date) {
        Transaction txn = executeInstallment(sipId, date);
        System.out.println("Installment processed: " + txn);
        return txn;
    }

    private Transaction executeInstallment(String sipId, String date) {
        Object lock = sipLocks.computeIfAbsent(sipId, k -> new Object());
        synchronized (lock) {
            SIP sip = getSIPById(sipId);
            if (sip.getStatus() != SIPStatus.ACTIVE)
                throw new IllegalStateException("SIP " + sipId + " is not active (status: " + sip.getStatus() + ")");

            Fund fund = db.getFundById(sip.getFundId());
            if (fund == null) throw new IllegalArgumentException("Fund not found for SIP: " + sipId);

            double nav = fund.getCurrentNAV();
            sip.recordInstallment(nav);

            Transaction txn = txnService.recordTransaction(
                    sip.getInvestorId(), sip.getFundId(), sipId,
                    TransactionType.BUY, sip.getMonthlyAmount(), nav, date);

            db.updateSIP(sip);
            db.insertSIPInstallment(sip, date, nav, txn.getUnits());
            return txn;
        }
    }

    public void processAllActiveSIPs(String date) {
        auth.requirePermission(Permission.PROCESS_ALL_SIPS);
        long wallStart = System.currentTimeMillis();
        List<SIP> activeSIPs = db.getAllSIPs().stream()
                .filter(s -> s.getStatus() == SIPStatus.ACTIVE)
                .toList();

        System.out.println("\nProcessing " + activeSIPs.size() + " active SIPs concurrently for date: " + date);
        List<AsyncTaskRunner.TaskResult<SIP, Transaction>> results =
                taskRunner.runAll(activeSIPs, sip -> executeInstallment(sip.getSipId(), date));

        int successCount = 0;
        for (AsyncTaskRunner.TaskResult<SIP, Transaction> res : results) {
            if (res.isSuccess()) {
                successCount++;
                System.out.printf("  [%s | %dms] %s -> %s%n",
                        res.threadName(), res.durationMs(), res.input().getSipId(), res.output());
            } else {
                System.out.printf("  [%s | %dms] Failed SIP %s: %s%n",
                        res.threadName(), res.durationMs(), res.input().getSipId(), res.error().getMessage());
            }
        }
        long elapsed = System.currentTimeMillis() - wallStart;
        System.out.printf("Processed %d/%d SIP installments concurrently in %d ms.%n%n",
                successCount, activeSIPs.size(), elapsed);
    }

    public String processAllActiveSIPsInBackground(String date) {
        auth.requirePermission(Permission.PROCESS_ALL_SIPS);
        List<SIP> activeSIPs = db.getAllSIPs().stream()
                .filter(s -> s.getStatus() == SIPStatus.ACTIVE)
                .toList();
        List<AsyncTaskRunner.TaskResult<SIP, Transaction>> results =
                taskRunner.runAll(activeSIPs, sip -> executeInstallment(sip.getSipId(), date));
        long ok = results.stream().filter(AsyncTaskRunner.TaskResult::isSuccess).count();
        return String.format("Processed %d/%d active SIPs for %s", ok, activeSIPs.size(), date);
    }

    public SIP pauseSIP(String sipId) {
        SIP sip = getSIPById(sipId);
        sip.setStatus(SIPStatus.PAUSED);
        db.updateSIP(sip);
        System.out.println("SIP paused: " + sip);
        return sip;
    }

    public SIP resumeSIP(String sipId) {
        SIP sip = getSIPById(sipId);
        if (sip.getStatus() != SIPStatus.PAUSED)
            throw new IllegalStateException("SIP is not paused.");
        sip.setStatus(SIPStatus.ACTIVE);
        db.updateSIP(sip);
        System.out.println("SIP resumed: " + sip);
        return sip;
    }

    public SIP cancelSIP(String sipId) {
        SIP sip = getSIPById(sipId);
        sip.setStatus(SIPStatus.CANCELLED);
        db.updateSIP(sip);
        System.out.println("SIP cancelled: " + sip);
        return sip;
    }

    public SIP modifySIPAmount(String sipId, double newAmount) {
        if (newAmount < 500) throw new IllegalArgumentException("Minimum SIP amount is ₹500.");
        SIP sip = getSIPById(sipId);
        sip.setMonthlyAmount(newAmount);
        db.updateSIP(sip);
        System.out.println("SIP amount updated: " + sip);
        return sip;
    }

    public void deleteSIP(String sipId) {
        getSIPById(sipId);
        if (db.deleteSIP(sipId)) {
            System.out.println("SIP deleted from MySQL: " + sipId);
        } else {
            System.out.println("Could not delete SIP: " + sipId);
        }
    }

    public SIP getSIPById(String sipId) {
        SIP sip = db.getSIPById(sipId);
        if (sip == null) throw new IllegalArgumentException("SIP not found: " + sipId);
        auth.requireInvestorAccess(sip.getInvestorId());
        return sip;
    }

    public List<SIP> getSIPsByInvestor(String investorId) {
        auth.requireInvestorAccess(investorId);
        return db.getSIPsByInvestor(investorId);
    }

    public void printSIPSummary(String investorId) {
        List<SIP> sips = getSIPsByInvestor(investorId);
        System.out.println("=======================================");
        System.out.println("  SIP SUMMARY — Investor: " + investorId);
        System.out.println("=======================================");
        for (SIP sip : sips) {
            Fund fund = db.getFundById(sip.getFundId());
            double currentNAV = fund != null ? fund.getCurrentNAV() : 0;
            System.out.println("  " + sip);
            if (currentNAV > 0) {
                System.out.println("    Current Value: ₹" +
                        String.format("%.2f", sip.getCurrentValue(currentNAV)) +
                        " | Gain/Loss: ₹" +
                        String.format("%.2f", sip.getGainLoss(currentNAV)));
            }
        }
        System.out.println("=======================================");
    }
}
