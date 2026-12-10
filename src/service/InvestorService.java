package service;

import db.DatabaseService;
import model.Investor;
import model.RiskProfile;

import java.util.List;

/**
 * InvestorService — CRUD and business operations on Investor records via MySQL.
 */
public class InvestorService {

    private DatabaseService db;

    public InvestorService(DatabaseService db) {
        this.db = db;
    }

    public Investor registerInvestor(Investor investor) {
        if (investor.getName() == null || investor.getName().isBlank())
            throw new IllegalArgumentException("Investor name cannot be empty.");
        if (investor.getEmail() == null || !investor.getEmail().contains("@"))
            throw new IllegalArgumentException("Invalid email address.");
        if (investor.getPhone() == null || investor.getPhone().length() != 10)
            throw new IllegalArgumentException("Phone must be 10 digits.");
        if (investor.getBankAccount() == null)
            throw new IllegalArgumentException("Bank account is required.");

        for (Investor inv : db.getAllInvestors()) {
            if (inv.getEmail().equalsIgnoreCase(investor.getEmail()))
                throw new IllegalArgumentException("Email already registered: " + investor.getEmail());
        }

        if (db.insertInvestor(investor)) {
            System.out.println("Investor registered: " + investor);
        }
        return investor;
    }

    public Investor getInvestorById(String investorId) {
        Investor inv = db.getInvestorById(investorId);
        if (inv == null) throw new IllegalArgumentException("Investor not found: " + investorId);
        return inv;
    }

    public List<Investor> getAllInvestors() {
        return db.getAllInvestors();
    }

    public List<Investor> getAllActiveInvestors() {
        return db.getAllInvestors().stream()
                 .filter(Investor::isActive)
                 .toList();
    }

    public Investor updateEmail(String investorId, String newEmail) {
        Investor inv = getInvestorById(investorId);
        if (newEmail == null || !newEmail.contains("@")) throw new IllegalArgumentException("Invalid email.");
        inv.setEmail(newEmail);
        db.updateInvestorEmail(investorId, newEmail);
        System.out.println("Email updated: " + inv);
        return inv;
    }

    public Investor updatePhone(String investorId, String newPhone) {
        Investor inv = getInvestorById(investorId);
        if (newPhone == null || newPhone.length() != 10) throw new IllegalArgumentException("Phone must be 10 digits.");
        inv.setPhone(newPhone);
        db.updateInvestorPhone(investorId, newPhone);
        System.out.println("Phone updated: " + inv);
        return inv;
    }

    public Investor assignRiskProfile(String investorId, RiskProfile rp) {
        Investor inv = getInvestorById(investorId);
        inv.setRiskProfile(rp);
        db.saveRiskProfile(investorId, rp);
        System.out.println("Risk profile saved for " + investorId + ": " + rp);
        return inv;
    }

    public void deactivateInvestor(String investorId) {
        getInvestorById(investorId);
        db.deactivateInvestor(investorId);
        System.out.println("Investor deactivated: " + investorId);
    }

    public void deleteInvestor(String investorId) {
        getInvestorById(investorId);
        if (db.deleteInvestor(investorId)) {
            System.out.println("Investor deleted from MySQL: " + investorId);
        } else {
            System.out.println("Could not delete investor: " + investorId);
        }
    }

    public void printInvestorSummary(String investorId) {
        Investor inv = getInvestorById(investorId);
        System.out.println("=======================================");
        System.out.println("  INVESTOR PROFILE");
        System.out.println("=======================================");
        System.out.println("  " + inv);
        System.out.println("  Address  : " + inv.getAddress());
        System.out.println("  Bank     : " + inv.getBankAccount());
        System.out.println("  Nominee  : " + inv.getNominee());
        System.out.println("  Risk     : " + (inv.getRiskProfile() != null ? inv.getRiskProfile() : "Not assessed"));
        System.out.println("=======================================");
    }
}
