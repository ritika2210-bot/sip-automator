package app;

import db.DBConnection;
import db.DatabaseService;
import enums.FundType;
import enums.RiskLevel;
import model.*;
import service.*;

import java.util.List;
import java.util.Scanner;

/**
 * SIP AUTOMATOR — Console App backed directly by MySQL via JDBC.
 */
public class SIPAutomatorApp {

    private static DatabaseService    db;
    private static InvestorService    investorSvc;
    private static FundService        fundSvc;
    private static TransactionService txnSvc;
    private static SIPService         sipSvc;
    private static PortfolioService   portfolioSvc;
    private static RedemptionService  redemptionSvc;
    private static TaxService         taxSvc;
    private static RebalancingService rebalanceSvc;
    private static Scanner            sc = new Scanner(System.in);

    public static void main(String[] args) {
        boot();
        mainMenu();
        System.out.println("\nGoodbye! All changes are saved in MySQL.");
    }

    private static void boot() {
        db            = new DatabaseService();
        txnSvc        = new TransactionService(db);
        investorSvc   = new InvestorService(db);
        fundSvc       = new FundService(db);
        sipSvc        = new SIPService(db, txnSvc);
        portfolioSvc  = new PortfolioService(db, txnSvc);
        redemptionSvc = new RedemptionService(db, txnSvc);
        taxSvc        = new TaxService(db);
        rebalanceSvc  = new RebalancingService(db, txnSvc);

        printBanner();
        if (DBConnection.testConnection()) {
            System.out.printf("  Connected to MySQL (SIPAutomator) — %d investors, %d funds, %d SIPs found.%n%n",
                    db.getAllInvestors().size(), db.getAllFunds().size(), db.getAllSIPs().size());
        } else {
            System.out.println("  Warning: MySQL connection failed. Check URL/USERNAME/PASSWORD in DBConnection.java.\n");
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  MAIN MENU
    // ══════════════════════════════════════════════════════════════════
    private static void mainMenu() {
        while (true) {
            System.out.println("\n==================================");
            System.out.println("            MAIN MENU");
            System.out.println("==================================");
            System.out.println("  1. Investor Management");
            System.out.println("  2. Fund Management");
            System.out.println("  3. SIP Management");
            System.out.println("  4. Portfolio & Reports");
            System.out.println("  5. Redeem Units");
            System.out.println("  6. Tax Report");
            System.out.println("  7. Rebalancing Report");
            System.out.println("  8. Test MySQL Connection");
            System.out.println("  9. Quick Demo (auto-run)");
            System.out.println("  0. Exit");
            System.out.println("==================================");
            System.out.print("  Enter choice: ");

            switch (readInt()) {
                case 1  -> investorMenu();
                case 2  -> fundMenu();
                case 3  -> sipMenu();
                case 4  -> reportMenu();
                case 5  -> redeemMenu();
                case 6  -> taxMenu();
                case 7  -> rebalanceMenu();
                case 8  -> {
                    if (DBConnection.testConnection()) System.out.println("MySQL connection is active.");
                }
                case 9  -> runDemo();
                case 0  -> { return; }
                default -> System.out.println("Invalid option.");
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  1. INVESTOR MENU (SELECT, INSERT, UPDATE, DELETE)
    // ══════════════════════════════════════════════════════════════════
    private static void investorMenu() {
        while (true) {
            System.out.println("\n-- INVESTOR MANAGEMENT --------------");
            System.out.println("  1. List all investors");
            System.out.println("  2. View investor profile");
            System.out.println("  3. Register new investor (INSERT)");
            System.out.println("  4. Update email (UPDATE)");
            System.out.println("  5. Update phone (UPDATE)");
            System.out.println("  6. Deactivate investor (UPDATE)");
            System.out.println("  7. Delete investor (DELETE)");
            System.out.println("  0. Back");
            System.out.print("  Choice: ");

            try {
                switch (readInt()) {
                    case 1 -> listAllInvestors();
                    case 2 -> {
                        System.out.print("  Investor ID: ");
                        investorSvc.printInvestorSummary(sc.nextLine().trim());
                    }
                    case 3 -> registerInvestor();
                    case 4 -> {
                        System.out.print("  Investor ID: "); String id = sc.nextLine().trim();
                        System.out.print("  New email  : "); String em = sc.nextLine().trim();
                        investorSvc.updateEmail(id, em);
                    }
                    case 5 -> {
                        System.out.print("  Investor ID: "); String id = sc.nextLine().trim();
                        System.out.print("  New phone  : "); String ph = sc.nextLine().trim();
                        investorSvc.updatePhone(id, ph);
                    }
                    case 6 -> {
                        System.out.print("  Investor ID: ");
                        investorSvc.deactivateInvestor(sc.nextLine().trim());
                    }
                    case 7 -> {
                        System.out.print("  Investor ID to delete: ");
                        investorSvc.deleteInvestor(sc.nextLine().trim());
                    }
                    case 0 -> { return; }
                    default -> System.out.println("Invalid option.");
                }
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
    }

    private static void listAllInvestors() {
        List<Investor> list = investorSvc.getAllActiveInvestors();
        System.out.println("\n  ACTIVE INVESTORS (" + list.size() + ")");
        System.out.println("  " + "-".repeat(60));
        for (Investor inv : list) System.out.println("  " + inv);
    }

    private static void registerInvestor() {
        System.out.println("\n  -- Register New Investor --");
        System.out.print("  Name        : "); String name  = sc.nextLine().trim();
        System.out.print("  Email       : "); String email = sc.nextLine().trim();
        System.out.print("  Phone       : "); String phone = sc.nextLine().trim();
        System.out.print("  Street      : "); String str   = sc.nextLine().trim();
        System.out.print("  City        : "); String city  = sc.nextLine().trim();
        System.out.print("  State       : "); String state = sc.nextLine().trim();
        System.out.print("  Pincode     : "); String pin   = sc.nextLine().trim();
        System.out.print("  Bank Name   : "); String bank  = sc.nextLine().trim();
        System.out.print("  Acct Number : "); String acct  = sc.nextLine().trim();
        System.out.print("  IFSC Code   : "); String ifsc  = sc.nextLine().trim();
        System.out.print("  Nominee Name: "); String nom   = sc.nextLine().trim();
        System.out.print("  Relationship: "); String rel   = sc.nextLine().trim();
        System.out.print("  Nominee DOB (yyyy-MM-dd or blank): "); String dob = sc.nextLine().trim();

        String id = db.nextInvestorId();
        Address     addr = new Address(str, city, state, pin);
        BankAccount ba   = new BankAccount(acct, bank, ifsc, "Savings");
        Nominee     n    = new Nominee(nom, rel, dob, 100.0);
        Investor    inv  = new Investor(id, name, email, phone, addr, ba, n,
                                        java.time.LocalDate.now().toString());

        System.out.println("  Risk Appetite: 1. LOW (30/70)  2. MEDIUM (60/40)  3. HIGH (75/25)");
        System.out.print("  Choice (1/2/3): ");
        int riskChoice = readInt();
        RiskLevel rl   = riskChoice == 1 ? RiskLevel.LOW
                       : riskChoice == 3 ? RiskLevel.HIGH
                       : RiskLevel.MEDIUM;
        int eq         = rl == RiskLevel.LOW ? 30 : rl == RiskLevel.HIGH ? 75 : 60;
        int score      = rl == RiskLevel.LOW ? 35 : rl == RiskLevel.HIGH ? 80 : 60;
        inv.setRiskProfile(new RiskProfile("RP-" + id, rl, eq, 100 - eq, score,
                            java.time.LocalDate.now().toString()));

        investorSvc.registerInvestor(inv);
    }

    // ══════════════════════════════════════════════════════════════════
    //  2. FUND MENU (SELECT, INSERT, UPDATE, DELETE)
    // ══════════════════════════════════════════════════════════════════
    private static void fundMenu() {
        while (true) {
            System.out.println("\n-- FUND MANAGEMENT ------------------");
            System.out.println("  1. List all funds");
            System.out.println("  2. View fund details");
            System.out.println("  3. Add new fund (INSERT)");
            System.out.println("  4. Update NAV (UPDATE)");
            System.out.println("  5. View NAV history");
            System.out.println("  6. Deactivate fund (UPDATE)");
            System.out.println("  7. Delete fund (DELETE)");
            System.out.println("  0. Back");
            System.out.print("  Choice: ");

            try {
                switch (readInt()) {
                    case 1 -> fundSvc.listAllFunds();
                    case 2 -> {
                        System.out.print("  Fund ID: ");
                        fundSvc.printFundDetails(sc.nextLine().trim());
                    }
                    case 3 -> addFund();
                    case 4 -> {
                        System.out.print("  Fund ID  : "); String fid = sc.nextLine().trim();
                        System.out.print("  New NAV  : "); double nav = readDouble();
                        System.out.print("  Date (yyyy-MM-dd): "); String dt = sc.nextLine().trim();
                        fundSvc.updateNAV(fid, nav, dt);
                    }
                    case 5 -> {
                        System.out.print("  Fund ID: "); String fid = sc.nextLine().trim();
                        List<NAVHistory> history = fundSvc.getNAVHistory(fid);
                        System.out.println("  NAV History for " + fid + ":");
                        for (NAVHistory n : history) System.out.println("    " + n);
                    }
                    case 6 -> {
                        System.out.print("  Fund ID: ");
                        fundSvc.deactivateFund(sc.nextLine().trim());
                    }
                    case 7 -> {
                        System.out.print("  Fund ID to delete: ");
                        fundSvc.deleteFund(sc.nextLine().trim());
                    }
                    case 0 -> { return; }
                    default -> System.out.println("Invalid option.");
                }
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
    }

    private static void addFund() {
        System.out.println("\n  -- Add New Fund --");
        System.out.print("  Fund Name               : "); String name  = sc.nextLine().trim();
        System.out.print("  Fund House              : "); String house = sc.nextLine().trim();
        System.out.print("  Type (EQUITY/DEBT/HYBRID/LIQUID): ");
        FundType type = FundType.valueOf(sc.nextLine().trim().toUpperCase());
        System.out.print("  Risk (LOW/MEDIUM/HIGH)  : ");
        RiskLevel risk = RiskLevel.valueOf(sc.nextLine().trim().toUpperCase());
        System.out.print("  Current NAV             : "); double nav = readDouble();
        System.out.print("  Expense Ratio (%)       : "); double exp = readDouble();
        System.out.print("  Inception Date (yyyy-MM-dd): "); String dt = sc.nextLine().trim();

        String fundId = db.nextFundId();
        Fund fund = new Fund(fundId, name, house, type, risk, nav, exp, dt);
        fundSvc.addFund(fund);
    }

    // ══════════════════════════════════════════════════════════════════
    //  3. SIP MENU (SELECT, INSERT, UPDATE, DELETE)
    // ══════════════════════════════════════════════════════════════════
    private static void sipMenu() {
        while (true) {
            System.out.println("\n-- SIP MANAGEMENT -------------------");
            System.out.println("  1. View my SIPs");
            System.out.println("  2. Create new SIP (INSERT)");
            System.out.println("  3. Process one SIP installment");
            System.out.println("  4. Process ALL active SIPs (monthly run)");
            System.out.println("  5. Pause SIP (UPDATE)");
            System.out.println("  6. Resume SIP (UPDATE)");
            System.out.println("  7. Cancel SIP (UPDATE)");
            System.out.println("  8. Modify SIP amount (UPDATE)");
            System.out.println("  9. Delete SIP (DELETE)");
            System.out.println(" 10. View transaction statement");
            System.out.println(" 11. Delete transaction (DELETE)");
            System.out.println("  0. Back");
            System.out.print("  Choice: ");

            try {
                switch (readInt()) {
                    case 1 -> {
                        System.out.print("  Investor ID: ");
                        sipSvc.printSIPSummary(sc.nextLine().trim());
                    }
                    case 2 -> createSIP();
                    case 3 -> {
                        System.out.print("  SIP ID          : "); String sid = sc.nextLine().trim();
                        System.out.print("  Date (yyyy-MM-dd): "); String dt = sc.nextLine().trim();
                        sipSvc.processInstallment(sid, dt);
                    }
                    case 4 -> {
                        System.out.print("  Date (yyyy-MM-dd): ");
                        sipSvc.processAllActiveSIPs(sc.nextLine().trim());
                    }
                    case 5 -> { System.out.print("  SIP ID: "); sipSvc.pauseSIP(sc.nextLine().trim()); }
                    case 6 -> { System.out.print("  SIP ID: "); sipSvc.resumeSIP(sc.nextLine().trim()); }
                    case 7 -> { System.out.print("  SIP ID: "); sipSvc.cancelSIP(sc.nextLine().trim()); }
                    case 8 -> {
                        System.out.print("  SIP ID     : "); String sid = sc.nextLine().trim();
                        System.out.print("  New amount : "); double amt = readDouble();
                        sipSvc.modifySIPAmount(sid, amt);
                    }
                    case 9 -> {
                        System.out.print("  SIP ID to delete: ");
                        sipSvc.deleteSIP(sc.nextLine().trim());
                    }
                    case 10 -> {
                        System.out.print("  Investor ID: ");
                        txnSvc.printStatement(sc.nextLine().trim());
                    }
                    case 11 -> {
                        System.out.print("  Transaction ID to delete: ");
                        txnSvc.deleteTransaction(sc.nextLine().trim());
                    }
                    case 0 -> { return; }
                    default -> System.out.println("Invalid option.");
                }
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
    }

    private static void createSIP() {
        System.out.println("\n  -- Create New SIP --");
        System.out.print("  Investor ID           : "); String inv = sc.nextLine().trim();
        System.out.print("  Fund ID               : "); String fid = sc.nextLine().trim();
        System.out.print("  Monthly Amount (₹)    : "); double amt = readDouble();
        System.out.print("  SIP Debit Day (1-28)  : "); int day    = readInt();
        System.out.print("  Start Date (yyyy-MM-dd): "); String sd = sc.nextLine().trim();
        System.out.print("  End Date (or leave blank): "); String ed = sc.nextLine().trim();
        System.out.print("  Total Installments (0=unlimited): "); int tot = readInt();
        sipSvc.createSIP(inv, fid, amt, day, sd, ed.isBlank() ? null : ed, tot);
    }

    // ══════════════════════════════════════════════════════════════════
    //  4. PORTFOLIO & REPORTS MENU
    // ══════════════════════════════════════════════════════════════════
    private static void reportMenu() {
        while (true) {
            System.out.println("\n-- PORTFOLIO & REPORTS --------------");
            System.out.println("  1. View portfolio snapshot");
            System.out.println("  2. View diversification breakdown");
            System.out.println("  3. Full portfolio report (all investors)");
            System.out.println("  0. Back");
            System.out.print("  Choice: ");

            try {
                switch (readInt()) {
                    case 1 -> { System.out.print("  Investor ID: "); portfolioSvc.printPortfolio(sc.nextLine().trim()); }
                    case 2 -> { System.out.print("  Investor ID: "); portfolioSvc.printDiversification(sc.nextLine().trim()); }
                    case 3 -> {
                        System.out.println("\n  === FULL PORTFOLIO REPORT — ALL INVESTORS ===");
                        for (Investor inv : db.getAllInvestors()) {
                            portfolioSvc.printPortfolio(inv.getInvestorId());
                        }
                    }
                    case 0 -> { return; }
                    default -> System.out.println("Invalid option.");
                }
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  5. REDEEM MENU
    // ══════════════════════════════════════════════════════════════════
    private static void redeemMenu() {
        System.out.println("\n-- REDEEM UNITS ---------------------");
        System.out.println("  1. Redeem by units (INSERT)");
        System.out.println("  2. Redeem by amount (INSERT)");
        System.out.println("  3. View investor redemptions");
        System.out.println("  4. Delete redemption (DELETE)");
        System.out.println("  0. Back");
        System.out.print("  Choice: ");
        int choice = readInt();
        if (choice == 0) return;
        try {
            if (choice == 3) {
                System.out.print("  Investor ID: ");
                for (Redemption r : redemptionSvc.getRedemptionsByInvestor(sc.nextLine().trim())) {
                    System.out.println("  " + r);
                }
                return;
            }
            if (choice == 4) {
                System.out.print("  Redemption ID to delete: ");
                redemptionSvc.deleteRedemption(sc.nextLine().trim());
                return;
            }
            System.out.print("  Investor ID           : "); String inv = sc.nextLine().trim();
            System.out.print("  Fund ID               : "); String fid = sc.nextLine().trim();
            System.out.print("  Date (yyyy-MM-dd)     : "); String dt  = sc.nextLine().trim();
            if (choice == 1) {
                System.out.print("  Units to redeem       : "); double units = readDouble();
                redemptionSvc.redeemByUnits(inv, fid, units, dt);
            } else {
                System.out.print("  Amount to redeem (₹)  : "); double amt = readDouble();
                redemptionSvc.redeemByAmount(inv, fid, amt, dt);
            }
        } catch (Exception e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  6. TAX REPORT MENU
    // ══════════════════════════════════════════════════════════════════
    private static void taxMenu() {
        System.out.println("\n-- TAX REPORT -----------------------");
        System.out.println("  1. Tax report for one investor");
        System.out.println("  2. Tax summary for all investors");
        System.out.println("  0. Back");
        System.out.print("  Choice: ");
        switch (readInt()) {
            case 1 -> { System.out.print("  Investor ID: "); taxSvc.printTaxReport(sc.nextLine().trim()); }
            case 2 -> {
                System.out.println("\n  === TAX SUMMARY — ALL INVESTORS ===");
                System.out.printf("  %-10s %-20s %12s %12s %12s%n",
                        "ID", "Name", "Total Gain", "Tax Owed", "LTCG");
                System.out.println("  " + "-".repeat(70));
                for (Investor inv : db.getAllInvestors()) {
                    String id = inv.getInvestorId();
                    System.out.printf("  %-10s %-20s %12.2f %12.2f %12.2f%n",
                            id, inv.getName(),
                            taxSvc.getTotalGain(id),
                            taxSvc.getTotalTaxLiability(id),
                            taxSvc.getLTCGAmount(id));
                }
            }
            case 0 -> {}
            default -> System.out.println("Invalid option.");
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  7. REBALANCING REPORT
    // ══════════════════════════════════════════════════════════════════
    private static void rebalanceMenu() {
        System.out.println("\n-- REBALANCING REPORT ---------------");
        System.out.println("  1. Report for one investor");
        System.out.println("  2. Report for all investors");
        System.out.println("  0. Back");
        System.out.print("  Choice: ");
        try {
            switch (readInt()) {
                case 1 -> { System.out.print("  Investor ID: "); rebalanceSvc.printRebalanceReport(sc.nextLine().trim()); }
                case 2 -> { for (Investor inv : db.getAllInvestors()) rebalanceSvc.printRebalanceReport(inv.getInvestorId()); }
                case 0 -> {}
                default -> System.out.println("Invalid option.");
            }
        } catch (Exception e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  9. QUICK DEMO
    // ══════════════════════════════════════════════════════════════════
    private static void runDemo() {
        System.out.println("\n======================================================");
        System.out.println("           QUICK DEMO — AUTO WALKTHROUGH");
        System.out.println("======================================================");
        pause();

        System.out.println("\nSTEP 1 — All Investors");
        listAllInvestors();

        System.out.println("\nSTEP 2 — All Available Funds");
        fundSvc.listAllFunds();
        pause();

        System.out.println("\nSTEP 3 — Ritika's SIPs (INV001)");
        sipSvc.printSIPSummary("INV001");
        pause();

        System.out.println("\nSTEP 4 — Process All Active SIPs for 2024-05-01");
        sipSvc.processAllActiveSIPs("2024-05-01");
        pause();

        System.out.println("\nSTEP 5 — Transaction Statement for Ritika (INV001)");
        txnSvc.printStatement("INV001");
        pause();

        System.out.println("\nSTEP 6 — Portfolio Snapshot for Ritika (INV001)");
        portfolioSvc.printPortfolio("INV001");
        pause();

        System.out.println("\nSTEP 7 — Diversification Breakdown for Arjun (INV002)");
        portfolioSvc.printDiversification("INV002");
        pause();

        System.out.println("\nSTEP 8 — Redeem 2 units from HDFC Top 100 (INV001, F001)");
        try {
            redemptionSvc.redeemByUnits("INV001", "F001", 2.0, "2024-05-02");
        } catch (Exception e) {
            System.out.println("  (Skipped: " + e.getMessage() + ")");
        }
        pause();

        System.out.println("\nSTEP 9 — Capital Gains Tax Report for Ritika (INV001)");
        taxSvc.printTaxReport("INV001");
        pause();

        System.out.println("\nSTEP 10 — Rebalancing Recommendation for Ritika (INV001)");
        rebalanceSvc.printRebalanceReport("INV001");
        pause();

        System.out.println("\nDemo complete! All data is read/updated directly in MySQL.");
    }

    private static void printBanner() {
        System.out.println("======================================================");
        System.out.println("      SIP AUTOMATOR — MySQL + JDBC Manager");
        System.out.println("         SIP | NAV | Portfolio | Tax | Rebalance");
        System.out.println("======================================================");
    }

    private static void pause() {
        System.out.print("\n  [Press ENTER to continue...]");
        sc.nextLine();
    }

    private static int readInt() {
        try {
            String line = sc.nextLine().trim();
            return Integer.parseInt(line);
        } catch (NumberFormatException e) { return -1; }
    }

    private static double readDouble() {
        try {
            String line = sc.nextLine().trim();
            return Double.parseDouble(line);
        } catch (NumberFormatException e) { return 0; }
    }
}
