package service;

import db.DatabaseService;
import enums.Permission;
import enums.TransactionType;
import model.Transaction;

import java.util.List;

/**
 * TransactionService — record, query, and delete transactions via MySQL.
 */
public class TransactionService {

    private final DatabaseService db;
    private final AuthService     auth;

    public TransactionService(DatabaseService db) {
        this(db, new AuthService(db));
    }

    public TransactionService(DatabaseService db, AuthService auth) {
        this.db   = db;
        this.auth = auth;
    }

    public Transaction recordTransaction(String investorId, String fundId, String sipId,
                                         TransactionType type, double amount,
                                         double nav, String date) {
        auth.requireInvestorAccess(investorId);
        if (amount <= 0) throw new IllegalArgumentException("Amount must be positive.");
        if (nav <= 0)    throw new IllegalArgumentException("NAV must be positive.");

        String txnId = db.nextTxnId();
        Transaction txn = new Transaction(txnId, investorId, fundId, sipId, type, amount, nav, date);
        db.insertTransaction(txn);
        return txn;
    }

    public void deleteTransaction(String txnId) {
        auth.requirePermission(Permission.MANAGE_ALL_INVESTORS);
        if (db.deleteTransaction(txnId)) {
            System.out.println("Transaction deleted from MySQL: " + txnId);
        } else {
            System.out.println("Transaction not found: " + txnId);
        }
    }

    public List<Transaction> getTransactionsByInvestor(String investorId) {
        auth.requireInvestorAccess(investorId);
        return db.getTransactionsByInvestor(investorId);
    }

    public List<Transaction> getTransactionsByFund(String fundId) {
        auth.requirePermission(Permission.MANAGE_FUNDS);
        return db.getTransactionsByFund(fundId);
    }

    public List<Transaction> getBuyTransactions(String investorId, String fundId) {
        auth.requireInvestorAccess(investorId);
        return db.getTransactionsByInvestor(investorId).stream()
                 .filter(t -> t.getFundId().equals(fundId) && t.getType() == TransactionType.BUY)
                 .toList();
    }

    public double getTotalInvested(String investorId, String fundId) {
        auth.requireInvestorAccess(investorId);
        return getBuyTransactions(investorId, fundId)
               .stream().mapToDouble(Transaction::getAmount).sum();
    }

    public double getTotalUnitsHeld(String investorId, String fundId) {
        auth.requireInvestorAccess(investorId);
        List<Transaction> txns = db.getTransactionsByInvestor(investorId);
        double bought = txns.stream()
                .filter(t -> t.getFundId().equals(fundId) && t.getType() == TransactionType.BUY)
                .mapToDouble(Transaction::getUnits).sum();
        double sold = txns.stream()
                .filter(t -> t.getFundId().equals(fundId) && t.getType() == TransactionType.SELL)
                .mapToDouble(Transaction::getUnits).sum();
        return bought - sold;
    }

    public void printStatement(String investorId) {
        List<Transaction> txns = getTransactionsByInvestor(investorId);
        System.out.println("=======================================");
        System.out.println("  TRANSACTION STATEMENT — " + investorId);
        System.out.println("=======================================");
        if (txns.isEmpty()) {
            System.out.println("  No transactions found.");
        } else {
            for (Transaction t : txns) System.out.println("  " + t);
        }
        System.out.println("=======================================");
    }
}
