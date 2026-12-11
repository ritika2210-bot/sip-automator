package db;

import enums.*;
import model.*;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * DatabaseService — thread-safe JDBC layer for all SELECT (executeQuery)
 * and INSERT / UPDATE / DELETE (executeUpdate) operations on MySQL.
 */
public class DatabaseService {

    private final Map<String, Integer> lastIssuedIds = new ConcurrentHashMap<>();
    private final Object idLock = new Object();

    // ══════════════════════════════════════════════════════════════════
    //  INVESTORS (SELECT, INSERT, UPDATE, DELETE)
    // ══════════════════════════════════════════════════════════════════

    public List<Investor> getAllInvestors() {
        List<Investor> list = new ArrayList<>();
        String sql = "SELECT i.investor_id, i.name, i.email, i.phone, i.is_active, i.registration_date, " +
                     "a.street, a.city, a.state, a.pincode, a.country, " +
                     "b.account_number, b.bank_name, b.ifsc_code, b.account_type, b.is_verified, " +
                     "n.name AS nom_name, n.relationship AS nom_rel, n.date_of_birth AS nom_dob, n.share_percentage, " +
                     "r.profile_id, r.risk_level, r.equity_percent, r.debt_percent, r.risk_score, r.assessment_date " +
                     "FROM investors i " +
                     "LEFT JOIN addresses a ON i.investor_id = a.investor_id " +
                     "LEFT JOIN bank_accounts b ON i.investor_id = b.investor_id " +
                     "LEFT JOIN nominees n ON i.investor_id = n.investor_id " +
                     "LEFT JOIN risk_profiles r ON i.investor_id = r.investor_id " +
                     "ORDER BY i.investor_id";

        try (Connection conn = DBConnection.getConnection();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                list.add(mapInvestor(rs));
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching investors: " + e.getMessage());
        }
        return list;
    }

    public Investor getInvestorById(String investorId) {
        String sql = "SELECT i.investor_id, i.name, i.email, i.phone, i.is_active, i.registration_date, " +
                     "a.street, a.city, a.state, a.pincode, a.country, " +
                     "b.account_number, b.bank_name, b.ifsc_code, b.account_type, b.is_verified, " +
                     "n.name AS nom_name, n.relationship AS nom_rel, n.date_of_birth AS nom_dob, n.share_percentage, " +
                     "r.profile_id, r.risk_level, r.equity_percent, r.debt_percent, r.risk_score, r.assessment_date " +
                     "FROM investors i " +
                     "LEFT JOIN addresses a ON i.investor_id = a.investor_id " +
                     "LEFT JOIN bank_accounts b ON i.investor_id = b.investor_id " +
                     "LEFT JOIN nominees n ON i.investor_id = n.investor_id " +
                     "LEFT JOIN risk_profiles r ON i.investor_id = r.investor_id " +
                     "WHERE i.investor_id = ?";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, investorId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapInvestor(rs);
                }
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching investor: " + e.getMessage());
        }
        return null;
    }

    public boolean insertInvestor(Investor inv) {
        String invSql  = "INSERT INTO investors (investor_id, name, email, phone, is_active, registration_date) VALUES (?,?,?,?,?,?)";
        String addrSql = "INSERT INTO addresses (investor_id, street, city, state, pincode, country) VALUES (?,?,?,?,?,?)";
        String bankSql = "INSERT INTO bank_accounts (investor_id, account_number, bank_name, ifsc_code, account_type, is_verified) VALUES (?,?,?,?,?,?)";
        String nomSql  = "INSERT INTO nominees (investor_id, name, relationship, date_of_birth, share_percentage) VALUES (?,?,?,?,?)";

        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement(invSql)) {
                    ps.setString(1, inv.getInvestorId());
                    ps.setString(2, inv.getName());
                    ps.setString(3, inv.getEmail());
                    ps.setString(4, inv.getPhone());
                    ps.setBoolean(5, inv.isActive());
                    ps.setString(6, inv.getRegistrationDate());
                    ps.executeUpdate();
                }

                if (inv.getAddress() != null) {
                    Address a = inv.getAddress();
                    try (PreparedStatement ps = conn.prepareStatement(addrSql)) {
                        ps.setString(1, inv.getInvestorId());
                        ps.setString(2, a.getStreet());
                        ps.setString(3, a.getCity());
                        ps.setString(4, a.getState());
                        ps.setString(5, a.getPincode());
                        ps.setString(6, a.getCountry() != null ? a.getCountry() : "India");
                        ps.executeUpdate();
                    }
                }

                if (inv.getBankAccount() != null) {
                    BankAccount b = inv.getBankAccount();
                    try (PreparedStatement ps = conn.prepareStatement(bankSql)) {
                        ps.setString(1, inv.getInvestorId());
                        ps.setString(2, b.getAccountNumber());
                        ps.setString(3, b.getBankName());
                        ps.setString(4, b.getIfscCode());
                        ps.setString(5, b.getAccountType());
                        ps.setBoolean(6, b.isVerified());
                        ps.executeUpdate();
                    }
                }

                if (inv.getNominee() != null) {
                    Nominee n = inv.getNominee();
                    try (PreparedStatement ps = conn.prepareStatement(nomSql)) {
                        ps.setString(1, inv.getInvestorId());
                        ps.setString(2, n.getName());
                        ps.setString(3, n.getRelationship());
                        setDateOrNull(ps, 4, n.getDateOfBirth());
                        ps.setDouble(5, n.getSharePercentage());
                        ps.executeUpdate();
                    }
                }

                if (inv.getRiskProfile() != null) {
                    saveRiskProfile(conn, inv.getInvestorId(), inv.getRiskProfile());
                }
                conn.commit();
                return true;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("DB error inserting investor: " + e.getMessage());
            return false;
        }
    }

    public boolean updateInvestorEmail(String investorId, String email) {
        String sql = "UPDATE investors SET email = ? WHERE investor_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email);
            ps.setString(2, investorId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error updating email: " + e.getMessage());
            return false;
        }
    }

    public boolean updateInvestorPhone(String investorId, String phone) {
        String sql = "UPDATE investors SET phone = ? WHERE investor_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, phone);
            ps.setString(2, investorId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error updating phone: " + e.getMessage());
            return false;
        }
    }

    public boolean deactivateInvestor(String investorId) {
        String sql = "UPDATE investors SET is_active = FALSE WHERE investor_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, investorId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error deactivating investor: " + e.getMessage());
            return false;
        }
    }

    public boolean saveRiskProfile(String investorId, RiskProfile rp) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                boolean ok = saveRiskProfile(conn, investorId, rp);
                conn.commit();
                return ok;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("DB error saving risk profile: " + e.getMessage());
            return false;
        }
    }

    private boolean saveRiskProfile(Connection conn, String investorId, RiskProfile rp) throws SQLException {
        String deleteSql = "DELETE FROM risk_profiles WHERE investor_id = ?";
        String insertSql = "INSERT INTO risk_profiles (profile_id, investor_id, risk_level, equity_percent, debt_percent, risk_score, assessment_date) VALUES (?,?,?,?,?,?,?)";
        try (PreparedStatement psDel = conn.prepareStatement(deleteSql)) {
            psDel.setString(1, investorId);
            psDel.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
            ps.setString(1, rp.getProfileId());
            ps.setString(2, investorId);
            ps.setString(3, rp.getRiskLevel().name());
            ps.setInt(4, rp.getEquityPercent());
            ps.setInt(5, rp.getDebtPercent());
            ps.setInt(6, rp.getRiskScore());
            setDateOrNull(ps, 7, rp.getAssessmentDate());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean deleteInvestor(String investorId) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                executeDeleteById(conn, "DELETE FROM capital_gains WHERE investor_id = ?", investorId);
                executeDeleteById(conn, "DELETE FROM redemptions WHERE investor_id = ?", investorId);
                executeDeleteById(conn, "DELETE FROM transactions WHERE investor_id = ?", investorId);
                executeDeleteById(conn, "DELETE FROM sip_installments WHERE sip_id IN (SELECT sip_id FROM sips WHERE investor_id = ?)", investorId);
                executeDeleteById(conn, "DELETE FROM sips WHERE investor_id = ?", investorId);
                executeDeleteById(conn, "DELETE FROM risk_profiles WHERE investor_id = ?", investorId);
                executeDeleteById(conn, "DELETE FROM nominees WHERE investor_id = ?", investorId);
                executeDeleteById(conn, "DELETE FROM bank_accounts WHERE investor_id = ?", investorId);
                executeDeleteById(conn, "DELETE FROM addresses WHERE investor_id = ?", investorId);
                boolean deleted = executeDeleteById(conn, "DELETE FROM investors WHERE investor_id = ?", investorId) > 0;
                conn.commit();
                return deleted;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("DB error deleting investor: " + e.getMessage());
            return false;
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  FUNDS & NAV HISTORY (SELECT, INSERT, UPDATE, DELETE)
    // ══════════════════════════════════════════════════════════════════

    public List<Fund> getAllFunds() {
        List<Fund> list = new ArrayList<>();
        String sql = "SELECT f.fund_id, f.fund_name, f.fund_house, f.fund_type, f.risk_level, " +
                     "f.current_nav, f.expense_ratio, f.inception_date, f.is_active, " +
                     "m.manager_id, m.name AS mgr_name, m.experience_years, m.qualification " +
                     "FROM funds f LEFT JOIN fund_managers m ON f.manager_id = m.manager_id " +
                     "ORDER BY f.fund_id";

        try (Connection conn = DBConnection.getConnection();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                list.add(mapFund(rs));
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching funds: " + e.getMessage());
        }
        return list;
    }

    public Fund getFundById(String fundId) {
        String sql = "SELECT f.fund_id, f.fund_name, f.fund_house, f.fund_type, f.risk_level, " +
                     "f.current_nav, f.expense_ratio, f.inception_date, f.is_active, " +
                     "m.manager_id, m.name AS mgr_name, m.experience_years, m.qualification " +
                     "FROM funds f LEFT JOIN fund_managers m ON f.manager_id = m.manager_id " +
                     "WHERE f.fund_id = ?";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, fundId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapFund(rs);
                }
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching fund: " + e.getMessage());
        }
        return null;
    }

    public boolean insertFund(Fund f) {
        String checkMgrSql  = "SELECT manager_id FROM fund_managers WHERE manager_id = ?";
        String insertMgrSql = "INSERT INTO fund_managers (manager_id, name, experience_years, qualification) VALUES (?,?,?,?)";
        String fundSql      = "INSERT INTO funds (fund_id, fund_name, fund_house, fund_type, risk_level, current_nav, expense_ratio, inception_date, is_active, manager_id) VALUES (?,?,?,?,?,?,?,?,?,?)";

        try (Connection conn = DBConnection.getConnection()) {
            String mgrId = null;
            if (f.getFundManager() != null) {
                FundManager fm = f.getFundManager();
                mgrId = fm.getManagerId();
                boolean mgrExists = false;
                try (PreparedStatement psCheck = conn.prepareStatement(checkMgrSql)) {
                    psCheck.setString(1, mgrId);
                    try (ResultSet rs = psCheck.executeQuery()) {
                        mgrExists = rs.next();
                    }
                }
                if (!mgrExists) {
                    try (PreparedStatement psMgr = conn.prepareStatement(insertMgrSql)) {
                        psMgr.setString(1, fm.getManagerId());
                        psMgr.setString(2, fm.getName());
                        psMgr.setInt(3, fm.getExperienceYears());
                        psMgr.setString(4, fm.getQualification());
                        psMgr.executeUpdate();
                    }
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(fundSql)) {
                ps.setString(1, f.getFundId());
                ps.setString(2, f.getFundName());
                ps.setString(3, f.getFundHouse());
                ps.setString(4, f.getFundType().name());
                ps.setString(5, f.getRiskLevel().name());
                ps.setDouble(6, f.getCurrentNAV());
                ps.setDouble(7, f.getExpenseRatio());
                setDateOrNull(ps, 8, f.getInceptionDate());
                ps.setBoolean(9, f.isActive());
                if (mgrId != null) ps.setString(10, mgrId); else ps.setNull(10, Types.VARCHAR);
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            System.err.println("DB error inserting fund: " + e.getMessage());
            return false;
        }
    }

    public boolean updateFundNAV(String fundId, double newNAV, NAVHistory navHist) {
        String updateSql = "UPDATE funds SET current_nav = ? WHERE fund_id = ?";
        String histSql   = "INSERT INTO nav_history (nav_id, fund_id, nav_date, nav) VALUES (?,?,?,?) " +
                           "ON DUPLICATE KEY UPDATE nav = VALUES(nav)";

        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                    ps.setDouble(1, newNAV);
                    ps.setString(2, fundId);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement(histSql)) {
                    ps.setString(1, navHist.getNavId());
                    ps.setString(2, navHist.getFundId());
                    ps.setString(3, navHist.getDate());
                    ps.setDouble(4, navHist.getNav());
                    ps.executeUpdate();
                }
                conn.commit();
                return true;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("DB error updating NAV: " + e.getMessage());
            return false;
        }
    }

    public boolean deactivateFund(String fundId) {
        String sql = "UPDATE funds SET is_active = FALSE WHERE fund_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, fundId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error deactivating fund: " + e.getMessage());
            return false;
        }
    }

    public boolean deleteFund(String fundId) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                executeDeleteById(conn, "DELETE FROM capital_gains WHERE fund_id = ?", fundId);
                executeDeleteById(conn, "DELETE FROM redemptions WHERE fund_id = ?", fundId);
                executeDeleteById(conn, "DELETE FROM transactions WHERE fund_id = ?", fundId);
                executeDeleteById(conn, "DELETE FROM sip_installments WHERE sip_id IN (SELECT sip_id FROM sips WHERE fund_id = ?)", fundId);
                executeDeleteById(conn, "DELETE FROM sips WHERE fund_id = ?", fundId);
                executeDeleteById(conn, "DELETE FROM nav_history WHERE fund_id = ?", fundId);
                boolean deleted = executeDeleteById(conn, "DELETE FROM funds WHERE fund_id = ?", fundId) > 0;
                conn.commit();
                return deleted;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("DB error deleting fund: " + e.getMessage());
            return false;
        }
    }

    public List<NAVHistory> getNAVByFund(String fundId) {
        List<NAVHistory> list = new ArrayList<>();
        String sql = "SELECT nav_id, fund_id, nav_date, nav FROM nav_history WHERE fund_id = ? ORDER BY nav_date, nav_id";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, fundId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    NAVHistory n = new NAVHistory();
                    n.setNavId(rs.getString("nav_id"));
                    n.setFundId(rs.getString("fund_id"));
                    n.setDate(rs.getString("nav_date"));
                    n.setNav(rs.getDouble("nav"));
                    list.add(n);
                }
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching NAV history: " + e.getMessage());
        }
        return list;
    }

    // ══════════════════════════════════════════════════════════════════
    //  SIPS & INSTALLMENTS (SELECT, INSERT, UPDATE, DELETE)
    // ══════════════════════════════════════════════════════════════════

    public List<SIP> getAllSIPs() {
        List<SIP> list = new ArrayList<>();
        String sql = "SELECT sip_id, investor_id, fund_id, monthly_amount, sip_day, start_date, end_date, " +
                     "status, total_installments, paid_installments, total_invested, total_units " +
                     "FROM sips ORDER BY sip_id";

        try (Connection conn = DBConnection.getConnection();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                list.add(mapSIP(rs));
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching SIPs: " + e.getMessage());
        }
        return list;
    }

    public SIP getSIPById(String sipId) {
        String sql = "SELECT sip_id, investor_id, fund_id, monthly_amount, sip_day, start_date, end_date, " +
                     "status, total_installments, paid_installments, total_invested, total_units " +
                     "FROM sips WHERE sip_id = ?";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, sipId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapSIP(rs);
                }
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching SIP: " + e.getMessage());
        }
        return null;
    }

    public List<SIP> getSIPsByInvestor(String investorId) {
        List<SIP> list = new ArrayList<>();
        String sql = "SELECT sip_id, investor_id, fund_id, monthly_amount, sip_day, start_date, end_date, " +
                     "status, total_installments, paid_installments, total_invested, total_units " +
                     "FROM sips WHERE investor_id = ? ORDER BY sip_id";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, investorId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapSIP(rs));
                }
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching investor SIPs: " + e.getMessage());
        }
        return list;
    }

    public boolean insertSIP(SIP s) {
        String sql = "INSERT INTO sips (sip_id, investor_id, fund_id, monthly_amount, sip_day, start_date, end_date, " +
                     "status, total_installments, paid_installments, total_invested, total_units) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, s.getSipId());
            ps.setString(2, s.getInvestorId());
            ps.setString(3, s.getFundId());
            ps.setDouble(4, s.getMonthlyAmount());
            ps.setInt(5, s.getSipDay());
            ps.setString(6, s.getStartDate());
            setDateOrNull(ps, 7, s.getEndDate());
            ps.setString(8, s.getStatus().name());
            ps.setInt(9, s.getTotalInstallments());
            ps.setInt(10, s.getPaidInstallments());
            ps.setDouble(11, s.getTotalInvested());
            ps.setDouble(12, s.getTotalUnits());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error inserting SIP: " + e.getMessage());
            return false;
        }
    }

    public boolean updateSIP(SIP s) {
        String sql = "UPDATE sips SET monthly_amount = ?, status = ?, paid_installments = ?, total_invested = ?, total_units = ? WHERE sip_id = ?";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDouble(1, s.getMonthlyAmount());
            ps.setString(2, s.getStatus().name());
            ps.setInt(3, s.getPaidInstallments());
            ps.setDouble(4, s.getTotalInvested());
            ps.setDouble(5, s.getTotalUnits());
            ps.setString(6, s.getSipId());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error updating SIP: " + e.getMessage());
            return false;
        }
    }

    public boolean insertSIPInstallment(SIP sip, String date, double nav, double units) {
        String monthDate = (date != null && date.length() >= 7)
                ? date.substring(0, 7) + "-01"
                : new Date(System.currentTimeMillis()).toString().substring(0, 7) + "-01";
        String upsertSql = "INSERT INTO sip_installments (sip_id, installment_month, amount, nav, units, status, processed_at) " +
                           "VALUES (?,?,?,?,?,'SUCCESS',CURRENT_TIMESTAMP) " +
                           "ON DUPLICATE KEY UPDATE amount = VALUES(amount), nav = VALUES(nav), units = VALUES(units), " +
                           "status = 'SUCCESS', processed_at = CURRENT_TIMESTAMP";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(upsertSql)) {
            ps.setString(1, sip.getSipId());
            ps.setString(2, monthDate);
            ps.setDouble(3, sip.getMonthlyAmount());
            ps.setDouble(4, nav);
            ps.setDouble(5, units);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error recording SIP installment: " + e.getMessage());
            return false;
        }
    }

    public boolean deleteSIP(String sipId) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                executeDeleteById(conn, "DELETE FROM sip_installments WHERE sip_id = ?", sipId);
                executeDeleteById(conn, "DELETE FROM transactions WHERE sip_id = ?", sipId);
                boolean deleted = executeDeleteById(conn, "DELETE FROM sips WHERE sip_id = ?", sipId) > 0;
                conn.commit();
                return deleted;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("DB error deleting SIP: " + e.getMessage());
            return false;
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  TRANSACTIONS (SELECT, INSERT, DELETE)
    // ══════════════════════════════════════════════════════════════════

    public List<Transaction> getTransactionsByInvestor(String investorId) {
        List<Transaction> list = new ArrayList<>();
        String sql = "SELECT transaction_id, investor_id, fund_id, sip_id, transaction_type, amount, nav, units, transaction_date, remarks " +
                     "FROM transactions WHERE investor_id = ? ORDER BY transaction_date, transaction_id";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, investorId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapTransaction(rs));
                }
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching transactions: " + e.getMessage());
        }
        return list;
    }

    public List<Transaction> getTransactionsByFund(String fundId) {
        List<Transaction> list = new ArrayList<>();
        String sql = "SELECT transaction_id, investor_id, fund_id, sip_id, transaction_type, amount, nav, units, transaction_date, remarks " +
                     "FROM transactions WHERE fund_id = ? ORDER BY transaction_date, transaction_id";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, fundId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapTransaction(rs));
                }
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching fund transactions: " + e.getMessage());
        }
        return list;
    }

    public boolean insertTransaction(Transaction t) {
        String sql = "INSERT INTO transactions (transaction_id, investor_id, fund_id, sip_id, transaction_type, amount, nav, units, transaction_date, remarks) " +
                     "VALUES (?,?,?,?,?,?,?,?,?,?)";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, t.getTransactionId());
            ps.setString(2, t.getInvestorId());
            ps.setString(3, t.getFundId());
            if (t.getSipId() != null && !t.getSipId().isBlank()) ps.setString(4, t.getSipId());
            else ps.setNull(4, Types.VARCHAR);
            ps.setString(5, t.getType().name());
            ps.setDouble(6, t.getAmount());
            ps.setDouble(7, t.getNav());
            ps.setDouble(8, t.getUnits());
            ps.setString(9, t.getTransactionDate());
            ps.setString(10, t.getRemarks());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error inserting transaction: " + e.getMessage());
            return false;
        }
    }

    public boolean deleteTransaction(String transactionId) {
        String sql = "DELETE FROM transactions WHERE transaction_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, transactionId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error deleting transaction: " + e.getMessage());
            return false;
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  REDEMPTIONS & CAPITAL GAINS (SELECT, INSERT, DELETE)
    // ══════════════════════════════════════════════════════════════════

    public List<Redemption> getRedemptionsByInvestor(String investorId) {
        List<Redemption> list = new ArrayList<>();
        String sql = "SELECT redemption_id, investor_id, fund_id, redeemed_units, redeemed_amount, nav_at_redemption, redemption_date, is_processed, remarks " +
                     "FROM redemptions WHERE investor_id = ? ORDER BY redemption_date, redemption_id";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, investorId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Redemption r = new Redemption();
                    r.setRedemptionId(rs.getString("redemption_id"));
                    r.setInvestorId(rs.getString("investor_id"));
                    r.setFundId(rs.getString("fund_id"));
                    r.setRedeemedUnits(rs.getDouble("redeemed_units"));
                    r.setRedeemedAmount(rs.getDouble("redeemed_amount"));
                    r.setNavAtRedemption(rs.getDouble("nav_at_redemption"));
                    r.setRedemptionDate(rs.getString("redemption_date"));
                    r.setProcessed(rs.getBoolean("is_processed"));
                    r.setRemarks(nullSafe(rs.getString("remarks")));
                    list.add(r);
                }
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching redemptions: " + e.getMessage());
        }
        return list;
    }

    public boolean insertRedemption(Redemption r) {
        String sql = "INSERT INTO redemptions (redemption_id, investor_id, fund_id, redeemed_units, redeemed_amount, nav_at_redemption, redemption_date, is_processed, remarks) " +
                     "VALUES (?,?,?,?,?,?,?,?,?)";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, r.getRedemptionId());
            ps.setString(2, r.getInvestorId());
            ps.setString(3, r.getFundId());
            ps.setDouble(4, r.getRedeemedUnits());
            ps.setDouble(5, r.getRedeemedAmount());
            ps.setDouble(6, r.getNavAtRedemption());
            ps.setString(7, r.getRedemptionDate());
            ps.setBoolean(8, r.isProcessed());
            ps.setString(9, r.getRemarks());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error inserting redemption: " + e.getMessage());
            return false;
        }
    }

    public boolean deleteRedemption(String redemptionId) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                executeDeleteById(conn, "DELETE FROM capital_gains WHERE redemption_id = ?", redemptionId);
                boolean deleted = executeDeleteById(conn, "DELETE FROM redemptions WHERE redemption_id = ?", redemptionId) > 0;
                conn.commit();
                return deleted;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("DB error deleting redemption: " + e.getMessage());
            return false;
        }
    }

    public List<CapitalGain> getCapitalGainsByInvestor(String investorId) {
        List<CapitalGain> list = new ArrayList<>();
        String sql = "SELECT gain_id, investor_id, fund_id, redemption_id, buy_nav, sell_nav, units, " +
                     "gain_amount, gain_type, tax_category, tax_rate, tax_amount, holding_days, computed_date " +
                     "FROM capital_gains WHERE investor_id = ? ORDER BY computed_date, gain_id";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, investorId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    CapitalGain cg = new CapitalGain();
                    cg.setGainId(rs.getString("gain_id"));
                    cg.setInvestorId(rs.getString("investor_id"));
                    cg.setFundId(rs.getString("fund_id"));
                    cg.setRedemptionId(rs.getString("redemption_id"));
                    cg.setBuyNAV(rs.getDouble("buy_nav"));
                    cg.setSellNAV(rs.getDouble("sell_nav"));
                    cg.setUnits(rs.getDouble("units"));
                    cg.setCostBasis(cg.getUnits() * cg.getBuyNAV());
                    cg.setSaleValue(cg.getUnits() * cg.getSellNAV());
                    cg.setGainAmount(rs.getDouble("gain_amount"));
                    cg.setGainType(GainType.valueOf(rs.getString("gain_type")));
                    cg.setTaxCategory(TaxCategory.valueOf(rs.getString("tax_category")));
                    cg.setTaxRate(rs.getDouble("tax_rate"));
                    cg.setTaxAmount(rs.getDouble("tax_amount"));
                    cg.setHoldingDays(rs.getInt("holding_days"));
                    cg.setComputedDate(rs.getString("computed_date"));
                    list.add(cg);
                }
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching capital gains: " + e.getMessage());
        }
        return list;
    }

    public boolean insertCapitalGain(CapitalGain cg) {
        String sql = "INSERT INTO capital_gains (gain_id, investor_id, fund_id, redemption_id, buy_nav, sell_nav, units, " +
                     "gain_amount, gain_type, tax_category, tax_rate, tax_amount, holding_days, computed_date) " +
                     "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, cg.getGainId());
            ps.setString(2, cg.getInvestorId());
            ps.setString(3, cg.getFundId());
            ps.setString(4, cg.getRedemptionId());
            ps.setDouble(5, cg.getBuyNAV());
            ps.setDouble(6, cg.getSellNAV());
            ps.setDouble(7, cg.getUnits());
            ps.setDouble(8, cg.getGainAmount());
            ps.setString(9, cg.getGainType().name());
            ps.setString(10, cg.getTaxCategory().name());
            ps.setDouble(11, cg.getTaxRate());
            ps.setDouble(12, cg.getTaxAmount());
            ps.setInt(13, cg.getHoldingDays());
            setDateOrNull(ps, 14, cg.getComputedDate());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error inserting capital gain: " + e.getMessage());
            return false;
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  USER ACCOUNTS & ROLE-BASED ACCESS (SELECT, INSERT, UPDATE, DELETE)
    // ══════════════════════════════════════════════════════════════════

    public void ensureUserAccountsTable() {
        String ddl = "CREATE TABLE IF NOT EXISTS user_accounts (" +
                     "user_id VARCHAR(20) PRIMARY KEY, " +
                     "username VARCHAR(50) NOT NULL UNIQUE, " +
                     "password_hash VARCHAR(128) NOT NULL, " +
                     "role ENUM('FUND_COMPANY', 'INVESTOR') NOT NULL, " +
                     "investor_id VARCHAR(20) NULL, " +
                     "company_name VARCHAR(100) NULL, " +
                     "is_active BOOLEAN DEFAULT TRUE, " +
                     "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, " +
                     "CONSTRAINT fk_user_investor FOREIGN KEY (investor_id) " +
                     "REFERENCES investors(investor_id) ON DELETE CASCADE" +
                     ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci";
        String permDdl = "CREATE TABLE IF NOT EXISTS role_permissions (" +
                         "role ENUM('FUND_COMPANY', 'INVESTOR') NOT NULL, " +
                         "permission VARCHAR(64) NOT NULL, " +
                         "PRIMARY KEY (role, permission)" +
                         ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci";
        String auditDdl = "CREATE TABLE IF NOT EXISTS access_audit_logs (" +
                          "log_id BIGINT AUTO_INCREMENT PRIMARY KEY, " +
                          "user_id VARCHAR(20) NULL, " +
                          "username VARCHAR(50) NULL, " +
                          "role ENUM('FUND_COMPANY', 'INVESTOR') NULL, " +
                          "action VARCHAR(100) NOT NULL, " +
                          "target_resource VARCHAR(100) NULL, " +
                          "status ENUM('ALLOWED', 'DENIED') NOT NULL, " +
                          "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP" +
                          ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci";
        try (Connection conn = DBConnection.getConnection();
             Statement st = conn.createStatement()) {
            st.execute(ddl);
            st.execute(permDdl);
            st.execute(auditDdl);
        } catch (SQLException e) {
            System.err.println("DB error ensuring RBAC tables: " + e.getMessage());
        }
    }

    public void upsertRolePermission(UserRole role, Permission permission) {
        String sql = "INSERT IGNORE INTO role_permissions (role, permission) VALUES (?, ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, role.name());
            ps.setString(2, permission.name());
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("DB error saving role permission: " + e.getMessage());
        }
    }

    public void updateInvestorPasswordHash(String investorId, String passwordHash) {
        String sql = "UPDATE investors SET password_hash = ? WHERE investor_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, passwordHash);
            ps.setString(2, investorId);
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("DB error updating investor password hash: " + e.getMessage());
        }
    }

    public void insertAuditLog(String userId, String username, UserRole role,
                               String action, String targetResource, String status) {
        String sql = "INSERT INTO access_audit_logs (user_id, username, role, action, target_resource, status) " +
                     "VALUES (?,?,?,?,?,?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (userId != null) ps.setString(1, userId); else ps.setNull(1, Types.VARCHAR);
            if (username != null) ps.setString(2, username); else ps.setNull(2, Types.VARCHAR);
            if (role != null) ps.setString(3, role.name()); else ps.setNull(3, Types.VARCHAR);
            ps.setString(4, action);
            if (targetResource != null) ps.setString(5, targetResource); else ps.setNull(5, Types.VARCHAR);
            ps.setString(6, status);
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("DB error writing audit log: " + e.getMessage());
        }
    }

    public List<String> getRecentAuditLogs(int limit) {
        List<String> logs = new ArrayList<>();
        String sql = "SELECT log_id, COALESCE(username,'anonymous') AS uname, COALESCE(role,'NONE') AS urole, " +
                     "action, COALESCE(target_resource,'-') AS target, status, created_at " +
                     "FROM access_audit_logs ORDER BY log_id DESC LIMIT ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    logs.add(String.format("#%d [%s] %-10s | %-12s | %-22s | %-14s | %s",
                            rs.getLong("log_id"),
                            rs.getString("created_at"),
                            rs.getString("uname"),
                            rs.getString("urole"),
                            rs.getString("action"),
                            rs.getString("target"),
                            rs.getString("status")));
                }
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching audit logs: " + e.getMessage());
        }
        return logs;
    }

    public UserAccount getUserByUsername(String username) {
        String sql = "SELECT user_id, username, password_hash, role, investor_id, company_name, is_active, created_at " +
                     "FROM user_accounts WHERE username = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapUserAccount(rs);
                }
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching user: " + e.getMessage());
        }
        return null;
    }

    public List<UserAccount> getAllUsers() {
        List<UserAccount> list = new ArrayList<>();
        String sql = "SELECT user_id, username, password_hash, role, investor_id, company_name, is_active, created_at " +
                     "FROM user_accounts ORDER BY user_id";
        try (Connection conn = DBConnection.getConnection();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                list.add(mapUserAccount(rs));
            }
        } catch (SQLException e) {
            System.err.println("DB error fetching users: " + e.getMessage());
        }
        return list;
    }

    public boolean insertUserAccount(UserAccount user) {
        String sql = "INSERT INTO user_accounts (user_id, username, password_hash, role, investor_id, company_name, is_active) " +
                     "VALUES (?,?,?,?,?,?,?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, user.getUserId());
            ps.setString(2, user.getUsername());
            ps.setString(3, user.getPasswordHash());
            ps.setString(4, user.getRole().name());
            if (user.getInvestorId() != null && !user.getInvestorId().isBlank()) {
                ps.setString(5, user.getInvestorId());
            } else {
                ps.setNull(5, Types.VARCHAR);
            }
            if (user.getCompanyName() != null && !user.getCompanyName().isBlank()) {
                ps.setString(6, user.getCompanyName());
            } else {
                ps.setNull(6, Types.VARCHAR);
            }
            ps.setBoolean(7, user.isActive());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error inserting user account: " + e.getMessage());
            return false;
        }
    }

    public boolean updateUserPasswordHash(String userId, String passwordHash) {
        String sql = "UPDATE user_accounts SET password_hash = ? WHERE user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, passwordHash);
            ps.setString(2, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error updating password hash: " + e.getMessage());
            return false;
        }
    }

    public boolean updateUserActive(String userId, boolean active) {
        String sql = "UPDATE user_accounts SET is_active = ? WHERE user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setBoolean(1, active);
            ps.setString(2, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error updating user status: " + e.getMessage());
            return false;
        }
    }

    public boolean deleteUserAccount(String userId) {
        String sql = "DELETE FROM user_accounts WHERE user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("DB error deleting user account: " + e.getMessage());
            return false;
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  ID GENERATION (using Statement + executeQuery)
    // ══════════════════════════════════════════════════════════════════

    public String nextInvestorId()   { return nextId("INV", "investors", "investor_id"); }
    public String nextFundId()       { return nextId("F", "funds", "fund_id"); }
    public String nextSIPId()        { return nextId("SIP", "sips", "sip_id"); }
    public String nextTxnId()        { return nextId("TXN", "transactions", "transaction_id"); }
    public String nextRedemptionId() { return nextId("RED", "redemptions", "redemption_id"); }
    public String nextGainId()       { return nextId("CG", "capital_gains", "gain_id"); }
    public String nextNAVId()        { return nextId("NAV", "nav_history", "nav_id"); }
    public String nextUserId()       { return nextId("USR", "user_accounts", "user_id"); }

    private String nextId(String prefix, String tableName, String idColumn) {
        synchronized (idLock) {
            int dbMax = 0;
            String sql = "SELECT " + idColumn + " FROM " + tableName;
            try (Connection conn = DBConnection.getConnection();
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery(sql)) {
                while (rs.next()) {
                    String id = rs.getString(1);
                    if (id != null && id.startsWith(prefix)) {
                        try {
                            int num = Integer.parseInt(id.substring(prefix.length()));
                            if (num > dbMax) dbMax = num;
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            } catch (SQLException e) {
                System.err.println("DB error generating next ID: " + e.getMessage());
            }
            int lastIssued = lastIssuedIds.getOrDefault(tableName, 0);
            int next = Math.max(dbMax, lastIssued) + 1;
            lastIssuedIds.put(tableName, next);
            return String.format("%s%03d", prefix, next);
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  ROW-TO-OBJECT MAPPERS (using simple setters)
    // ══════════════════════════════════════════════════════════════════

    private Investor mapInvestor(ResultSet rs) throws SQLException {
        Address addr = new Address();
        addr.setStreet(nullSafe(rs.getString("street")));
        addr.setCity(nullSafe(rs.getString("city")));
        addr.setState(nullSafe(rs.getString("state")));
        addr.setPincode(nullSafe(rs.getString("pincode")));
        String country = rs.getString("country");
        addr.setCountry(country != null && !country.isBlank() ? country : "India");

        BankAccount ba = new BankAccount();
        ba.setAccountNumber(nullSafe(rs.getString("account_number")));
        ba.setBankName(nullSafe(rs.getString("bank_name")));
        ba.setIfscCode(nullSafe(rs.getString("ifsc_code")));
        ba.setAccountType(nullSafe(rs.getString("account_type")));
        ba.setVerified(rs.getBoolean("is_verified"));

        Nominee nom = new Nominee();
        nom.setName(nullSafe(rs.getString("nom_name")));
        nom.setRelationship(nullSafe(rs.getString("nom_rel")));
        nom.setDateOfBirth(nullSafe(rs.getString("nom_dob")));
        nom.setSharePercentage(rs.getDouble("share_percentage"));

        Investor inv = new Investor();
        inv.setInvestorId(rs.getString("investor_id"));
        inv.setName(rs.getString("name"));
        inv.setEmail(rs.getString("email"));
        inv.setPhone(nullSafe(rs.getString("phone")));
        inv.setAddress(addr);
        inv.setBankAccount(ba);
        inv.setNominee(nom);
        inv.setRegistrationDate(nullSafe(rs.getString("registration_date")));
        inv.setActive(rs.getBoolean("is_active"));

        String profileId = rs.getString("profile_id");
        if (profileId != null) {
            RiskProfile rp = new RiskProfile();
            rp.setProfileId(profileId);
            rp.setRiskLevel(RiskLevel.valueOf(rs.getString("risk_level")));
            rp.setEquityPercent(rs.getInt("equity_percent"));
            rp.setDebtPercent(rs.getInt("debt_percent"));
            rp.setRiskScore(rs.getInt("risk_score"));
            rp.setAssessmentDate(nullSafe(rs.getString("assessment_date")));
            inv.setRiskProfile(rp);
        }
        return inv;
    }

    private Fund mapFund(ResultSet rs) throws SQLException {
        Fund f = new Fund();
        f.setFundId(rs.getString("fund_id"));
        f.setFundName(rs.getString("fund_name"));
        f.setFundHouse(nullSafe(rs.getString("fund_house")));
        f.setFundType(FundType.valueOf(rs.getString("fund_type")));
        f.setRiskLevel(RiskLevel.valueOf(rs.getString("risk_level")));
        f.setCurrentNAV(rs.getDouble("current_nav"));
        f.setExpenseRatio(rs.getDouble("expense_ratio"));
        f.setInceptionDate(nullSafe(rs.getString("inception_date")));
        f.setActive(rs.getBoolean("is_active"));

        String mgrId = rs.getString("manager_id");
        if (mgrId != null) {
            FundManager fm = new FundManager();
            fm.setManagerId(mgrId);
            fm.setName(nullSafe(rs.getString("mgr_name")));
            fm.setExperienceYears(rs.getInt("experience_years"));
            fm.setQualification(nullSafe(rs.getString("qualification")));
            f.setFundManager(fm);
        }
        return f;
    }

    private SIP mapSIP(ResultSet rs) throws SQLException {
        SIP s = new SIP();
        s.setSipId(rs.getString("sip_id"));
        s.setInvestorId(rs.getString("investor_id"));
        s.setFundId(rs.getString("fund_id"));
        s.setMonthlyAmount(rs.getDouble("monthly_amount"));
        s.setSipDay(rs.getInt("sip_day"));
        s.setStartDate(rs.getString("start_date"));
        s.setEndDate(rs.getString("end_date"));
        s.setStatus(SIPStatus.valueOf(rs.getString("status")));
        s.setTotalInstallments(rs.getInt("total_installments"));
        s.setPaidInstallments(rs.getInt("paid_installments"));
        s.setTotalInvested(rs.getDouble("total_invested"));
        s.setTotalUnits(rs.getDouble("total_units"));
        return s;
    }

    private Transaction mapTransaction(ResultSet rs) throws SQLException {
        Transaction t = new Transaction();
        t.setTransactionId(rs.getString("transaction_id"));
        t.setInvestorId(rs.getString("investor_id"));
        t.setFundId(rs.getString("fund_id"));
        t.setSipId(rs.getString("sip_id"));
        t.setType(TransactionType.valueOf(rs.getString("transaction_type")));
        t.setAmount(rs.getDouble("amount"));
        t.setNav(rs.getDouble("nav"));
        t.setUnits(rs.getDouble("units"));
        t.setTransactionDate(rs.getString("transaction_date"));
        t.setRemarks(nullSafe(rs.getString("remarks")));
        return t;
    }

    private UserAccount mapUserAccount(ResultSet rs) throws SQLException {
        UserAccount u = new UserAccount();
        u.setUserId(rs.getString("user_id"));
        u.setUsername(rs.getString("username"));
        u.setPasswordHash(rs.getString("password_hash"));
        u.setRole(UserRole.valueOf(rs.getString("role")));
        u.setInvestorId(rs.getString("investor_id"));
        u.setCompanyName(rs.getString("company_name"));
        u.setActive(rs.getBoolean("is_active"));
        u.setCreatedAt(nullSafe(rs.getString("created_at")));
        return u;
    }

    private int executeDeleteById(Connection conn, String sql, String id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, id);
            return ps.executeUpdate();
        }
    }

    private void setDateOrNull(PreparedStatement ps, int index, String dateStr) throws SQLException {
        if (dateStr == null || dateStr.isBlank()) {
            ps.setNull(index, Types.DATE);
        } else {
            ps.setString(index, dateStr.trim());
        }
    }

    private String nullSafe(String s) {
        return s != null ? s : "";
    }
}
