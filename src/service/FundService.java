package service;

import db.DatabaseService;
import enums.FundType;
import enums.RiskLevel;
import model.Fund;
import model.NAVHistory;

import java.util.List;

/**
 * FundService — CRUD and NAV operations on Fund records via MySQL.
 */
public class FundService {

    private DatabaseService db;

    public FundService(DatabaseService db) {
        this.db = db;
    }

    public Fund addFund(Fund fund) {
        if (fund.getFundName() == null || fund.getFundName().isBlank())
            throw new IllegalArgumentException("Fund name cannot be empty.");
        if (fund.getCurrentNAV() <= 0)
            throw new IllegalArgumentException("NAV must be positive.");
        db.insertFund(fund);
        System.out.println("Fund added: " + fund);
        return fund;
    }

    public Fund getFundById(String fundId) {
        Fund fund = db.getFundById(fundId);
        if (fund == null) throw new IllegalArgumentException("Fund not found: " + fundId);
        return fund;
    }

    public List<Fund> getAllActiveFunds() {
        return db.getAllFunds().stream().filter(Fund::isActive).toList();
    }

    public List<Fund> getFundsByType(FundType type) {
        return db.getAllFunds().stream()
                 .filter(f -> f.isActive() && f.getFundType() == type)
                 .toList();
    }

    public List<Fund> getFundsByRisk(RiskLevel risk) {
        return db.getAllFunds().stream()
                 .filter(f -> f.isActive() && f.getRiskLevel() == risk)
                 .toList();
    }

    public Fund updateNAV(String fundId, double newNAV, String date) {
        if (newNAV <= 0) throw new IllegalArgumentException("NAV must be positive.");
        Fund fund = getFundById(fundId);
        fund.setCurrentNAV(newNAV);

        String navId = db.nextNAVId();
        NAVHistory navHist = new NAVHistory(navId, fundId, date, newNAV);
        db.updateFundNAV(fundId, newNAV, navHist);
        System.out.println("NAV updated: " + fund);
        return fund;
    }

    public List<NAVHistory> getNAVHistory(String fundId) {
        return db.getNAVByFund(fundId);
    }

    public void deactivateFund(String fundId) {
        getFundById(fundId);
        db.deactivateFund(fundId);
        System.out.println("Fund deactivated: " + fundId);
    }

    public void deleteFund(String fundId) {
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
