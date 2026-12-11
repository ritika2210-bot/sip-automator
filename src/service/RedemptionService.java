package service;

import db.DatabaseService;
import enums.Permission;
import enums.TaxCategory;
import enums.TransactionType;
import model.CapitalGain;
import model.Fund;
import model.Redemption;
import model.Transaction;

import java.util.List;

/**
 * RedemptionService — process fund redemptions and CapitalGain records via MySQL.
 */
public class RedemptionService {

    private final DatabaseService    db;
    private final TransactionService txnService;
    private final AuthService        auth;

    public RedemptionService(DatabaseService db, TransactionService txnService) {
        this(db, txnService, new AuthService(db));
    }

    public RedemptionService(DatabaseService db, TransactionService txnService, AuthService auth) {
        this.db         = db;
        this.txnService = txnService;
        this.auth       = auth;
    }

    public Redemption redeemByUnits(String investorId, String fundId,
                                    double units, String date) {
        auth.requireInvestorAccess(investorId);
        return processRedemption(investorId, fundId, units, 0, date);
    }

    public Redemption redeemByAmount(String investorId, String fundId,
                                     double amount, String date) {
        auth.requireInvestorAccess(investorId);
        return processRedemption(investorId, fundId, 0, amount, date);
    }

    private Redemption processRedemption(String investorId, String fundId,
                                         double units, double amount, String date) {
        if (db.getInvestorById(investorId) == null)
            throw new IllegalArgumentException("Investor not found: " + investorId);
        Fund fund = db.getFundById(fundId);
        if (fund == null)
            throw new IllegalArgumentException("Fund not found: " + fundId);

        double nav       = fund.getCurrentNAV();
        double unitsHeld = txnService.getTotalUnitsHeld(investorId, fundId);
        double unitsToSell = units > 0 ? units : (amount / nav);

        if (unitsToSell > unitsHeld)
            throw new IllegalStateException("Insufficient units. Held: " +
                    String.format("%.4f", unitsHeld) + ", Requested: " +
                    String.format("%.4f", unitsToSell));

        String redemptionId = db.nextRedemptionId();
        Redemption redemption;
        if (units > 0) {
            redemption = new Redemption(redemptionId, investorId, fundId, units, date);
        } else {
            redemption = new Redemption(redemptionId, investorId, fundId, date, amount);
        }
        redemption.process(nav);
        db.insertRedemption(redemption);

        txnService.recordTransaction(investorId, fundId, null,
                TransactionType.SELL, redemption.getRedeemedAmount(), nav, date);

        computeCapitalGain(investorId, fundId, redemption, date);

        System.out.println("Redemption processed: " + redemption);
        return redemption;
    }

    private void computeCapitalGain(String investorId, String fundId,
                                    Redemption redemption, String date) {
        List<Transaction> buys = txnService.getBuyTransactions(investorId, fundId);
        if (buys.isEmpty()) return;

        double totalAmount = buys.stream().mapToDouble(Transaction::getAmount).sum();
        double totalUnits  = buys.stream().mapToDouble(Transaction::getUnits).sum();
        double avgBuyNAV   = totalUnits > 0 ? totalAmount / totalUnits : 0;

        String firstBuyDate = buys.get(0).getTransactionDate();
        int holdingDays     = computeDaysDiff(firstBuyDate, date);

        Fund fund = db.getFundById(fundId);
        TaxCategory taxCat = determineTaxCategory(fund, holdingDays);

        String gainId = db.nextGainId();
        CapitalGain gain = new CapitalGain(gainId, investorId, fundId,
                redemption.getRedemptionId(),
                avgBuyNAV, redemption.getNavAtRedemption(),
                redemption.getRedeemedUnits(),
                holdingDays, taxCat, date);

        db.insertCapitalGain(gain);
        System.out.println("Capital Gain computed: " + gain);
    }

    private TaxCategory determineTaxCategory(Fund fund, int holdingDays) {
        boolean isEquity = fund.getFundType().name().equals("EQUITY") ||
                           fund.getFundType().name().equals("HYBRID");
        if (isEquity) {
            return holdingDays >= 365 ? TaxCategory.EQUITY_LTCG : TaxCategory.EQUITY_STCG;
        } else {
            return holdingDays >= 1095 ? TaxCategory.DEBT_LTCG : TaxCategory.DEBT_STCG;
        }
    }

    private int computeDaysDiff(String from, String to) {
        try {
            String[] f = from.split("-");
            String[] t = to.split("-");
            long fromDay = Integer.parseInt(f[0]) * 365L + Integer.parseInt(f[1]) * 30 + Integer.parseInt(f[2]);
            long toDay   = Integer.parseInt(t[0]) * 365L + Integer.parseInt(t[1]) * 30 + Integer.parseInt(t[2]);
            return (int) Math.abs(toDay - fromDay);
        } catch (Exception e) {
            return 0;
        }
    }

    public List<Redemption> getRedemptionsByInvestor(String investorId) {
        auth.requireInvestorAccess(investorId);
        return db.getRedemptionsByInvestor(investorId);
    }

    public void deleteRedemption(String redemptionId) {
        auth.requirePermission(Permission.MANAGE_ALL_INVESTORS);
        if (db.deleteRedemption(redemptionId)) {
            System.out.println("Redemption deleted from MySQL: " + redemptionId);
        } else {
            System.out.println("Redemption not found: " + redemptionId);
        }
    }
}
