package service;

import db.DatabaseService;
import enums.SIPStatus;
import enums.TransactionType;
import model.Fund;
import model.SIP;
import model.Transaction;

import java.util.List;

/**
 * SIPService — create, manage, delete, and process SIP installments via MySQL.
 */
public class SIPService {

    private DatabaseService    db;
    private TransactionService txnService;

    public SIPService(DatabaseService db, TransactionService txnService) {
        this.db         = db;
        this.txnService = txnService;
    }

    public SIP createSIP(String investorId, String fundId,
                         double monthlyAmount, int sipDay,
                         String startDate, String endDate, int totalInstallments) {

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

        System.out.println("Installment processed: " + txn);
        return txn;
    }

    public void processAllActiveSIPs(String date) {
        System.out.println("\nProcessing all active SIPs for date: " + date);
        int count = 0;
        for (SIP sip : db.getAllSIPs()) {
            if (sip.getStatus() == SIPStatus.ACTIVE) {
                try {
                    processInstallment(sip.getSipId(), date);
                    count++;
                } catch (Exception e) {
                    System.out.println("Failed SIP " + sip.getSipId() + ": " + e.getMessage());
                }
            }
        }
        System.out.println("Processed " + count + " SIP installments.\n");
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
        return sip;
    }

    public List<SIP> getSIPsByInvestor(String investorId) {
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
