package app;

import db.DBConnection;
import db.DatabaseService;
import enums.FundType;
import enums.Permission;
import enums.RiskLevel;
import enums.UserRole;
import model.*;
import service.*;

import java.util.List;
import java.util.Scanner;

/**
 * SIP AUTOMATOR — Role-Based Console App backed by MySQL via JDBC + Multithreading.
 */
public class SIPAutomatorApp {

    private static DatabaseService    db;
    private static AsyncTaskRunner    taskRunner;
    private static AuthService        auth;
    private static InvestorService    investorSvc;
    private static FundService        fundSvc;
    private static TransactionService txnSvc;
    private static SIPService         sipSvc;
    private static PortfolioService   portfolioSvc;
    private static RedemptionService  redemptionSvc;
    private static TaxService         taxSvc;
    private static RebalancingService rebalanceSvc;
    private static final Scanner      sc = new Scanner(System.in);

    public static void main(String[] args) {
        boot();
        try {
            authLoop();
        } finally {
            auth.logout();
            if (taskRunner != null) taskRunner.shutdown();
            DBConnection.shutdownPool();
        }
        System.out.println("\nGoodbye! All changes are saved in MySQL.");
    }

    private static void boot() {
        db            = new DatabaseService();
        taskRunner    = new AsyncTaskRunner();
        auth          = new AuthService(db);
        txnSvc        = new TransactionService(db, auth);
        investorSvc   = new InvestorService(db, auth);
        fundSvc       = new FundService(db, taskRunner, auth);
        sipSvc        = new SIPService(db, txnSvc, taskRunner, auth);
        portfolioSvc  = new PortfolioService(db, txnSvc, taskRunner, auth);
        redemptionSvc = new RedemptionService(db, txnSvc, auth);
        taxSvc        = new TaxService(db, taskRunner, auth);
        rebalanceSvc  = new RebalancingService(db, txnSvc, taskRunner, auth);

        printBanner();
        if (DBConnection.testConnection()) {
            auth.initializeAuthAndDefaults();
            System.out.printf("  Connected to MySQL (SIPAutomator) — %d investors, %d funds, %d SIPs, %d user accounts.%n%n",
                    db.getAllInvestors().size(), db.getAllFunds().size(),
                    db.getAllSIPs().size(), db.getAllUsers().size());
        } else {
            System.out.println("  Warning: MySQL connection failed. Check URL/USERNAME/PASSWORD in DBConnection.java.\n");
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  INITIAL ROLE SELECTION PORTAL (2 CHOICES: INDIVIDUAL OR COMPANY)
    // ══════════════════════════════════════════════════════════════════
    private static void authLoop() {
        while (true) {
            System.out.println("\n======================================================");
            System.out.println("  SELECT ACCESS MODE");
            System.out.println("======================================================");
            System.out.println("  1. As Individual");
            System.out.println("  2. As Company");
            System.out.println("======================================================");
            System.out.print("  Choice: ");

            if (!sc.hasNextLine()) return;
            switch (readInt()) {
                case 1 -> {
                    if (investorEntryMenu()) return;
                }
                case 2 -> {
                    if (loginByRole(UserRole.FUND_COMPANY)) return;
                }
                case 0 -> { return; }
                default -> System.out.println("  Invalid option. Please choose 1 or 2.");
            }
        }
    }

    private static boolean loginByRole(UserRole expectedRole) {
        String hint = expectedRole == UserRole.FUND_COMPANY
                ? "company / " + AuthService.DEFAULT_COMPANY_PASSWORD
                : "ritika / " + AuthService.DEFAULT_INDIVIDUAL_PASSWORD;
        System.out.println("\n  -- " + expectedRole.getDisplayName() + " Login (demo: " + hint + ") --");
        System.out.print("  Username : ");
        String username = sc.nextLine().trim();
        System.out.print("  Password : ");
        String password = sc.nextLine().trim();
        try {
            UserAccount user = auth.loginForRole(username, password, expectedRole);
            System.out.println("\n  Logged in as " + user.getUsername()
                    + " [" + user.getRole().getDisplayName() + "]"
                    + (user.isInvestor() ? " (Investor ID: " + user.getInvestorId() + ")" : ""));
            boolean exitApp = user.isFundCompany()
                    ? fundCompanyMenu(user)
                    : investorPortalMenu(user);
            auth.logout();
            return exitApp;
        } catch (Exception e) {
            System.out.println("  Login failed: " + e.getMessage());
            return false;
        }
    }

    private static boolean investorEntryMenu() {
        while (true) {
            System.out.println("\n-- INDIVIDUAL INVESTOR ACCESS -------");
            System.out.println("  1. Login (existing individual)");
            System.out.println("  2. Register as new individual");
            System.out.println("  0. Back");
            System.out.print("  Choice: ");
            if (!sc.hasNextLine()) return true;
            switch (readInt()) {
                case 1 -> {
                    if (loginByRole(UserRole.INVESTOR)) return true;
                }
                case 2 -> selfRegisterInvestor();
                case 0 -> { return false; }
                default -> System.out.println("  Invalid option.");
            }
        }
    }

    private static void selfRegisterInvestor() {
        System.out.println("\n  -- New Individual Investor Registration --");
        try {
            System.out.print("  Choose Username : "); String username = sc.nextLine().trim();
            System.out.print("  Choose Password (blank = " + AuthService.DEFAULT_INDIVIDUAL_PASSWORD + "): ");
            String password = sc.nextLine().trim();
            if (password.isBlank()) password = AuthService.DEFAULT_INDIVIDUAL_PASSWORD;
            Investor inv = promptInvestorDetails();
            UserAccount account = auth.registerInvestorWithAccount(inv, username, password);
            System.out.println("  Registered! Account created: " + account);
        } catch (Exception e) {
            System.out.println("  Registration failed: " + e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  FUND COMPANY PORTAL (FULL ADMIN / AMC ACCESS)
    // ══════════════════════════════════════════════════════════════════
    private static boolean fundCompanyMenu(UserAccount user) {
        while (true) {
            System.out.println("\n==================================");
            System.out.println("  FUND COMPANY MENU (" + user.getUsername() + ")");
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
            System.out.println(" 10. Multithreading & Auto-Scheduler");
            System.out.println(" 11. User & Role Access Management");
            System.out.println(" 12. Logout / Switch User");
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
                    if (DBConnection.testConnection()) {
                        System.out.println("MySQL connection is active. " + DBConnection.getPoolStatus());
                    }
                }
                case 9  -> runDemo();
                case 10 -> concurrencyMenu();
                case 11 -> userAccessMenu();
                case 12 -> {
                    taskRunner.stopScheduledTask();
                    System.out.println("  Logged out.");
                    return false;
                }
                case 0  -> { return true; }
                default -> System.out.println("Invalid option.");
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  INDIVIDUAL INVESTOR PORTAL (SCOPED TO OWN INVESTOR ID)
    // ══════════════════════════════════════════════════════════════════
    private static boolean investorPortalMenu(UserAccount user) {
        String myId = user.getInvestorId();
        while (true) {
            System.out.println("\n==================================");
            System.out.println("  INVESTOR PORTAL (" + user.getUsername() + " / " + myId + ")");
            System.out.println("==================================");
            System.out.println("  1. My Profile (View / Update)");
            System.out.println("  2. Browse Mutual Funds & NAV (Read-Only)");
            System.out.println("  3. My SIPs (Create / Pay / Pause / Resume)");
            System.out.println("  4. My Portfolio & Diversification");
            System.out.println("  5. Redeem My Units");
            System.out.println("  6. My Transaction Statement");
            System.out.println("  7. My Capital Gains Tax Report");
            System.out.println("  8. My Rebalancing Report");
            System.out.println("  9. Test MySQL Connection");
            System.out.println(" 10. Logout / Switch User");
            System.out.println("  0. Exit");
            System.out.println("==================================");
            System.out.print("  Enter choice: ");

            try {
                switch (readInt()) {
                    case 1 -> investorOwnProfileMenu(myId);
                    case 2 -> investorFundBrowseMenu();
                    case 3 -> investorOwnSIPMenu(myId);
                    case 4 -> investorOwnPortfolioMenu(myId);
                    case 5 -> investorOwnRedeemMenu(myId);
                    case 6 -> txnSvc.printStatement(myId);
                    case 7 -> taxSvc.printTaxReport(myId);
                    case 8 -> rebalanceSvc.printRebalanceReport(myId);
                    case 9 -> {
                        if (DBConnection.testConnection()) {
                            System.out.println("MySQL connection is active. " + DBConnection.getPoolStatus());
                        }
                    }
                    case 10 -> {
                        System.out.println("  Logged out.");
                        return false;
                    }
                    case 0 -> { return true; }
                    default -> System.out.println("Invalid option.");
                }
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
    }

    private static void investorOwnProfileMenu(String myId) {
        while (true) {
            System.out.println("\n-- MY PROFILE (" + myId + ") ----------");
            System.out.println("  1. View my profile");
            System.out.println("  2. Update my email");
            System.out.println("  3. Update my phone");
            System.out.println("  0. Back");
            System.out.print("  Choice: ");
            switch (readInt()) {
                case 1 -> investorSvc.printInvestorSummary(myId);
                case 2 -> {
                    System.out.print("  New email: ");
                    investorSvc.updateEmail(myId, sc.nextLine().trim());
                }
                case 3 -> {
                    System.out.print("  New phone: ");
                    investorSvc.updatePhone(myId, sc.nextLine().trim());
                }
                case 0 -> { return; }
                default -> System.out.println("Invalid option.");
            }
        }
    }

    private static void investorFundBrowseMenu() {
        while (true) {
            System.out.println("\n-- BROWSE MUTUAL FUNDS --------------");
            System.out.println("  1. List all active funds");
            System.out.println("  2. View fund details");
            System.out.println("  3. View NAV history");
            System.out.println("  0. Back");
            System.out.print("  Choice: ");
            switch (readInt()) {
                case 1 -> fundSvc.listAllFunds();
                case 2 -> {
                    System.out.print("  Fund ID: ");
                    fundSvc.printFundDetails(sc.nextLine().trim());
                }
                case 3 -> {
                    System.out.print("  Fund ID: "); String fid = sc.nextLine().trim();
                    List<NAVHistory> history = fundSvc.getNAVHistory(fid);
                    System.out.println("  NAV History for " + fid + ":");
                    for (NAVHistory n : history) System.out.println("    " + n);
                }
                case 0 -> { return; }
                default -> System.out.println("Invalid option.");
            }
        }
    }

    private static void investorOwnSIPMenu(String myId) {
        while (true) {
            System.out.println("\n-- MY SIP MANAGEMENT (" + myId + ") ---");
            System.out.println("  1. View my SIPs");
            System.out.println("  2. Create new SIP");
            System.out.println("  3. Pay / process one SIP installment");
            System.out.println("  4. Pause SIP");
            System.out.println("  5. Resume SIP");
            System.out.println("  6. Cancel SIP");
            System.out.println("  7. Modify SIP amount");
            System.out.println("  0. Back");
            System.out.print("  Choice: ");
            switch (readInt()) {
                case 1 -> sipSvc.printSIPSummary(myId);
                case 2 -> createSIPForInvestor(myId);
                case 3 -> {
                    System.out.print("  SIP ID          : "); String sid = sc.nextLine().trim();
                    System.out.print("  Date (yyyy-MM-dd): "); String dt = sc.nextLine().trim();
                    sipSvc.processInstallment(sid, dt);
                }
                case 4 -> { System.out.print("  SIP ID: "); sipSvc.pauseSIP(sc.nextLine().trim()); }
                case 5 -> { System.out.print("  SIP ID: "); sipSvc.resumeSIP(sc.nextLine().trim()); }
                case 6 -> { System.out.print("  SIP ID: "); sipSvc.cancelSIP(sc.nextLine().trim()); }
                case 7 -> {
                    System.out.print("  SIP ID     : "); String sid = sc.nextLine().trim();
                    System.out.print("  New amount : "); double amt = readDouble();
                    sipSvc.modifySIPAmount(sid, amt);
                }
                case 0 -> { return; }
                default -> System.out.println("Invalid option.");
            }
        }
    }

    private static void investorOwnPortfolioMenu(String myId) {
        System.out.println("\n-- MY PORTFOLIO (" + myId + ") --------");
        System.out.println("  1. Portfolio snapshot");
        System.out.println("  2. Diversification breakdown");
        System.out.println("  0. Back");
        System.out.print("  Choice: ");
        switch (readInt()) {
            case 1 -> portfolioSvc.printPortfolio(myId);
            case 2 -> portfolioSvc.printDiversification(myId);
            case 0 -> {}
            default -> System.out.println("Invalid option.");
        }
    }

    private static void investorOwnRedeemMenu(String myId) {
        System.out.println("\n-- REDEEM MY UNITS (" + myId + ") -----");
        System.out.println("  1. Redeem by units");
        System.out.println("  2. Redeem by amount");
        System.out.println("  3. View my redemptions");
        System.out.println("  0. Back");
        System.out.print("  Choice: ");
        int choice = readInt();
        if (choice == 0) return;
        if (choice == 3) {
            for (Redemption r : redemptionSvc.getRedemptionsByInvestor(myId)) {
                System.out.println("  " + r);
            }
            return;
        }
        System.out.print("  Fund ID               : "); String fid = sc.nextLine().trim();
        System.out.print("  Date (yyyy-MM-dd)     : "); String dt  = sc.nextLine().trim();
        if (choice == 1) {
            System.out.print("  Units to redeem       : "); double units = readDouble();
            redemptionSvc.redeemByUnits(myId, fid, units, dt);
        } else {
            System.out.print("  Amount to redeem (₹)  : "); double amt = readDouble();
            redemptionSvc.redeemByAmount(myId, fid, amt, dt);
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  1. INVESTOR MENU (FUND COMPANY)
    // ══════════════════════════════════════════════════════════════════
    private static void investorMenu() {
        while (true) {
            System.out.println("\n-- INVESTOR MANAGEMENT --------------");
            System.out.println("  1. List all investors");
            System.out.println("  2. View investor profile");
            System.out.println("  3. Register new investor + login (INSERT)");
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
        Investor inv = promptInvestorDetails();
        System.out.print("  Create login username (or blank to skip): ");
        String username = sc.nextLine().trim();
        if (!username.isBlank()) {
            System.out.print("  Login password: ");
            String password = sc.nextLine().trim();
            UserAccount acc = auth.registerInvestorWithAccount(inv, username, password);
            System.out.println("  Investor + login created: " + acc);
        } else {
            investorSvc.registerInvestor(inv);
        }
    }

    private static Investor promptInvestorDetails() {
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
        return inv;
    }

    // ══════════════════════════════════════════════════════════════════
    //  2. FUND MENU (FUND COMPANY)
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
    //  3. SIP MENU (FUND COMPANY)
    // ══════════════════════════════════════════════════════════════════
    private static void sipMenu() {
        while (true) {
            System.out.println("\n-- SIP MANAGEMENT -------------------");
            System.out.println("  1. View investor SIPs");
            System.out.println("  2. Create new SIP (INSERT)");
            System.out.println("  3. Process one SIP installment");
            System.out.println("  4. Process ALL active SIPs (concurrent run)");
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
                    case 2 -> {
                        System.out.print("  Investor ID           : ");
                        createSIPForInvestor(sc.nextLine().trim());
                    }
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

    private static void createSIPForInvestor(String investorId) {
        System.out.println("\n  -- Create New SIP --");
        System.out.print("  Fund ID               : "); String fid = sc.nextLine().trim();
        System.out.print("  Monthly Amount (₹)    : "); double amt = readDouble();
        System.out.print("  SIP Debit Day (1-28)  : "); int day    = readInt();
        System.out.print("  Start Date (yyyy-MM-dd): "); String sd = sc.nextLine().trim();
        System.out.print("  End Date (or leave blank): "); String ed = sc.nextLine().trim();
        System.out.print("  Total Installments (0=unlimited): "); int tot = readInt();
        sipSvc.createSIP(investorId, fid, amt, day, sd, ed.isBlank() ? null : ed, tot);
    }

    // ══════════════════════════════════════════════════════════════════
    //  4. PORTFOLIO & REPORTS MENU (FUND COMPANY)
    // ══════════════════════════════════════════════════════════════════
    private static void reportMenu() {
        while (true) {
            System.out.println("\n-- PORTFOLIO & REPORTS --------------");
            System.out.println("  1. View portfolio snapshot");
            System.out.println("  2. View diversification breakdown");
            System.out.println("  3. Full portfolio report (all investors, parallel)");
            System.out.println("  0. Back");
            System.out.print("  Choice: ");

            try {
                switch (readInt()) {
                    case 1 -> { System.out.print("  Investor ID: "); portfolioSvc.printPortfolio(sc.nextLine().trim()); }
                    case 2 -> { System.out.print("  Investor ID: "); portfolioSvc.printDiversification(sc.nextLine().trim()); }
                    case 3 -> portfolioSvc.printAllPortfoliosConcurrently();
                    case 0 -> { return; }
                    default -> System.out.println("Invalid option.");
                }
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  5. REDEEM MENU (FUND COMPANY)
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
    //  6. TAX REPORT MENU (FUND COMPANY)
    // ══════════════════════════════════════════════════════════════════
    private static void taxMenu() {
        System.out.println("\n-- TAX REPORT -----------------------");
        System.out.println("  1. Tax report for one investor");
        System.out.println("  2. Tax summary for all investors (parallel)");
        System.out.println("  0. Back");
        System.out.print("  Choice: ");
        switch (readInt()) {
            case 1 -> { System.out.print("  Investor ID: "); taxSvc.printTaxReport(sc.nextLine().trim()); }
            case 2 -> taxSvc.printAllTaxSummariesConcurrently();
            case 0 -> {}
            default -> System.out.println("Invalid option.");
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  7. REBALANCING REPORT (FUND COMPANY)
    // ══════════════════════════════════════════════════════════════════
    private static void rebalanceMenu() {
        System.out.println("\n-- REBALANCING REPORT ---------------");
        System.out.println("  1. Report for one investor");
        System.out.println("  2. Report for all investors (parallel)");
        System.out.println("  0. Back");
        System.out.print("  Choice: ");
        try {
            switch (readInt()) {
                case 1 -> { System.out.print("  Investor ID: "); rebalanceSvc.printRebalanceReport(sc.nextLine().trim()); }
                case 2 -> rebalanceSvc.printAllRebalanceReportsConcurrently();
                case 0 -> {}
                default -> System.out.println("Invalid option.");
            }
        } catch (Exception e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  10. MULTITHREADING & AUTO-SCHEDULER MENU (FUND COMPANY)
    // ══════════════════════════════════════════════════════════════════
    private static void concurrencyMenu() {
        while (true) {
            System.out.println("\n-- MULTITHREADING & AUTO-SCHEDULER ---");
            System.out.println("  Pool Size: " + AsyncTaskRunner.DEFAULT_POOL_SIZE + " | " + DBConnection.getPoolStatus()
                    + " | Scheduler: " + (taskRunner.isSchedulerRunning() ? "RUNNING" : "STOPPED"));
            System.out.println("  1. Process ALL active SIPs concurrently");
            System.out.println("  2. Simulate concurrent NAV market refresh (all funds)");
            System.out.println("  3. Run parallel reports (Portfolio + Tax + Rebalance)");
            System.out.println("  4. Start background auto-SIP scheduler");
            System.out.println("  5. Stop background auto-SIP scheduler");
            System.out.println("  6. View scheduler activity logs");
            System.out.println("  0. Back");
            System.out.print("  Choice: ");

            try {
                switch (readInt()) {
                    case 1 -> {
                        System.out.print("  Date (yyyy-MM-dd): ");
                        String dt = sc.nextLine().trim();
                        if (dt.isBlank()) dt = java.time.LocalDate.now().toString();
                        sipSvc.processAllActiveSIPs(dt);
                    }
                    case 2 -> {
                        System.out.print("  NAV Date (yyyy-MM-dd, blank=today): ");
                        String dt = sc.nextLine().trim();
                        if (dt.isBlank()) dt = java.time.LocalDate.now().toString();
                        fundSvc.simulateMarketNAVTickConcurrently(dt);
                    }
                    case 3 -> {
                        portfolioSvc.printAllPortfoliosConcurrently();
                        taxSvc.printAllTaxSummariesConcurrently();
                        rebalanceSvc.printAllRebalanceReportsConcurrently();
                    }
                    case 4 -> {
                        System.out.print("  Interval in seconds (e.g. 15): ");
                        int secs = readInt();
                        System.out.print("  Installment date (yyyy-MM-dd, blank=today): ");
                        String dt = sc.nextLine().trim();
                        final String runDate = dt.isBlank() ? java.time.LocalDate.now().toString() : dt;
                        boolean started = taskRunner.startScheduledTask(
                                secs,
                                () -> {
                                    String summary = sipSvc.processAllActiveSIPsInBackground(runDate);
                                    taskRunner.addLog("    -> " + summary);
                                },
                                "Auto-SIP (" + runDate + ")"
                        );
                        System.out.println(started
                                ? "  Background auto-SIP scheduler started (every " + secs + "s)."
                                : "  Scheduler is already running. Stop it first to reconfigure.");
                    }
                    case 5 -> System.out.println(taskRunner.stopScheduledTask()
                            ? "  Background auto-SIP scheduler stopped."
                            : "  Scheduler is not running.");
                    case 6 -> {
                        List<String> logs = taskRunner.getSchedulerLogs();
                        System.out.println("\n  -- Scheduler Logs (" + logs.size() + ") --");
                        if (logs.isEmpty()) System.out.println("  (no scheduler runs yet)");
                        else logs.forEach(l -> System.out.println("  " + l));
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
    //  11. USER & ROLE ACCESS MANAGEMENT (FUND COMPANY)
    // ══════════════════════════════════════════════════════════════════
    private static void userAccessMenu() {
        while (true) {
            System.out.println("\n-- USER & ROLE ACCESS MANAGEMENT ----");
            System.out.println("  1. List all user accounts");
            System.out.println("  2. Create Fund Company admin user");
            System.out.println("  3. Activate / Deactivate user account");
            System.out.println("  4. View role permissions matrix");
            System.out.println("  5. View RBAC access audit logs");
            System.out.println("  0. Back");
            System.out.print("  Choice: ");
            try {
                switch (readInt()) {
                    case 1 -> {
                        List<UserAccount> users = auth.getAllUsers();
                        System.out.println("\n  USER ACCOUNTS (" + users.size() + ")");
                        for (UserAccount u : users) System.out.println("  " + u);
                    }
                    case 2 -> {
                        System.out.print("  Username     : "); String un = sc.nextLine().trim();
                        System.out.print("  Password     : "); String pw = sc.nextLine().trim();
                        System.out.print("  Company Name : "); String cn = sc.nextLine().trim();
                        UserAccount created = auth.createFundCompanyAccount(un, pw, cn);
                        System.out.println("  Created: " + created);
                    }
                    case 3 -> {
                        System.out.print("  User ID (e.g. USR002): "); String uid = sc.nextLine().trim();
                        System.out.print("  Active? (true/false) : "); boolean active = Boolean.parseBoolean(sc.nextLine().trim());
                        System.out.println(auth.setUserActive(uid, active)
                                ? "  Updated user status."
                                : "  User not found.");
                    }
                    case 4 -> {
                        System.out.println("\n  FUND_COMPANY permissions: " + Permission.forRole(UserRole.FUND_COMPANY));
                        System.out.println("  INVESTOR permissions    : " + Permission.forRole(UserRole.INVESTOR) + " (own records only)");
                    }
                    case 5 -> {
                        List<String> logs = auth.getRecentAuditLogs(20);
                        System.out.println("\n  -- RBAC AUDIT LOGS (" + logs.size() + ") --");
                        if (logs.isEmpty()) System.out.println("  (no audit events yet)");
                        else logs.forEach(l -> System.out.println("  " + l));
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
        System.out.println("   SIP AUTOMATOR — MySQL + Multithreading + RBAC");
        System.out.println("       Fund Company Portal | Investor Portal");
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
