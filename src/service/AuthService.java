package service;

import db.DatabaseService;
import enums.Permission;
import enums.UserRole;
import model.Investor;
import model.UserAccount;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * AuthService — authentication, password hashing, thread-safe session management,
 * and role-based access control (FUND_COMPANY vs INVESTOR).
 */
public class AuthService {

    public static final String DEFAULT_COMPANY_PASSWORD    = "company";
    public static final String DEFAULT_INDIVIDUAL_PASSWORD = "individual";

    private static final ThreadLocal<UserAccount> SESSION = new ThreadLocal<>();

    private final DatabaseService db;

    public AuthService(DatabaseService db) {
        this.db = db;
    }

    // ── Thread-local session helpers (used by main thread and AsyncTaskRunner) ──

    public static UserAccount getCurrentSession() {
        return SESSION.get();
    }

    public static void setSession(UserAccount user) {
        if (user == null) SESSION.remove();
        else SESSION.set(user);
    }

    public static void clearSession() {
        SESSION.remove();
    }

    public static <T> T runWithSession(UserAccount user, Supplier<T> action) {
        UserAccount previous = SESSION.get();
        setSession(user);
        try {
            return action.get();
        } finally {
            setSession(previous);
        }
    }

    // ── Schema initialization & default accounts ──

    public void initializeAuthAndDefaults() {
        db.ensureUserAccountsTable();

        for (UserRole role : UserRole.values()) {
            for (Permission perm : Permission.forRole(role)) {
                db.upsertRolePermission(role, perm);
            }
        }

        UserAccount existingCompany = db.getUserByUsername("company");
        String companyHash = hashPassword(DEFAULT_COMPANY_PASSWORD);
        if (existingCompany == null) {
            UserAccount company = new UserAccount(
                    db.nextUserId(),
                    "company",
                    companyHash,
                    UserRole.FUND_COMPANY,
                    null,
                    "SIP Automator AMC"
            );
            db.insertUserAccount(company);
        } else if (existingCompany.getPasswordHash().equals(hashPassword("company123"))) {
            db.updateUserPasswordHash(existingCompany.getUserId(), companyHash);
        }

        String oldInvestorHash = hashPassword("investor123");
        String newInvestorHash = hashPassword(DEFAULT_INDIVIDUAL_PASSWORD);
        List<UserAccount> existingUsers = db.getAllUsers();
        Set<String> linkedInvestors = new HashSet<>();
        for (UserAccount u : existingUsers) {
            if (u.getInvestorId() != null) {
                linkedInvestors.add(u.getInvestorId());
                String effectiveHash = u.getPasswordHash();
                if (effectiveHash.equals(oldInvestorHash)) {
                    db.updateUserPasswordHash(u.getUserId(), newInvestorHash);
                    effectiveHash = newInvestorHash;
                }
                db.updateInvestorPasswordHash(u.getInvestorId(), effectiveHash);
            }
        }

        for (Investor inv : db.getAllInvestors()) {
            if (linkedInvestors.contains(inv.getInvestorId())) continue;
            String baseUsername = inv.getName().trim().split("\\s+")[0]
                    .toLowerCase().replaceAll("[^a-z0-9]", "");
            if (baseUsername.isEmpty() || db.getUserByUsername(baseUsername) != null) {
                baseUsername = inv.getInvestorId().toLowerCase();
            }
            if (db.getUserByUsername(baseUsername) == null) {
                UserAccount invUser = new UserAccount(
                        db.nextUserId(),
                        baseUsername,
                        newInvestorHash,
                        UserRole.INVESTOR,
                        inv.getInvestorId(),
                        null
                );
                db.insertUserAccount(invUser);
                db.updateInvestorPasswordHash(inv.getInvestorId(), newInvestorHash);
            }
        }
    }

    // ── Login / Logout / Registration ──

    public UserAccount login(String username, String rawPassword) {
        return loginInternal(username, rawPassword, null);
    }

    public UserAccount loginForRole(String username, String rawPassword, UserRole expectedRole) {
        return loginInternal(username, rawPassword, expectedRole);
    }

    private UserAccount loginInternal(String username, String rawPassword, UserRole expectedRole) {
        if (username == null || username.isBlank() || rawPassword == null) {
            throw new IllegalArgumentException("Username and password are required.");
        }
        String normalized = username.trim().toLowerCase();
        UserAccount user = db.getUserByUsername(normalized);
        if (user == null) {
            db.insertAuditLog(null, normalized, expectedRole, "LOGIN", "AUTH", "DENIED");
            throw new AccessControlException("Invalid username or password.");
        }
        if (!user.isActive()) {
            db.insertAuditLog(user.getUserId(), user.getUsername(), user.getRole(), "LOGIN_INACTIVE", "AUTH", "DENIED");
            throw new AccessControlException("Account is deactivated: " + username);
        }
        if (!user.getPasswordHash().equals(hashPassword(rawPassword))) {
            db.insertAuditLog(user.getUserId(), user.getUsername(), user.getRole(), "LOGIN_BAD_PASSWORD", "AUTH", "DENIED");
            throw new AccessControlException("Invalid username or password.");
        }
        if (expectedRole != null && user.getRole() != expectedRole) {
            db.insertAuditLog(user.getUserId(), user.getUsername(), user.getRole(),
                    "LOGIN_ROLE_MISMATCH", expectedRole.name(), "DENIED");
            throw new AccessControlException(
                    "Account '" + user.getUsername() + "' belongs to "
                            + user.getRole().getDisplayName() + ", not " + expectedRole.getDisplayName() + ".");
        }
        setSession(user);
        db.insertAuditLog(user.getUserId(), user.getUsername(), user.getRole(), "LOGIN", "AUTH", "ALLOWED");
        return user;
    }

    public void logout() {
        clearSession();
    }

    public UserAccount registerInvestorWithAccount(Investor investor, String username, String rawPassword) {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("Username cannot be empty.");
        }
        String normalized = username.trim().toLowerCase();
        if (rawPassword == null || rawPassword.length() < 4) {
            throw new IllegalArgumentException("Password must be at least 4 characters.");
        }
        if (db.getUserByUsername(normalized) != null) {
            throw new IllegalArgumentException("Username already taken: " + normalized);
        }
        for (Investor existing : db.getAllInvestors()) {
            if (existing.getEmail().equalsIgnoreCase(investor.getEmail())) {
                throw new IllegalArgumentException("Email already registered: " + investor.getEmail());
            }
        }
        if (!db.insertInvestor(investor)) {
            throw new IllegalStateException("Failed to save investor record.");
        }
        String hash = hashPassword(rawPassword);
        UserAccount account = new UserAccount(
                db.nextUserId(),
                normalized,
                hash,
                UserRole.INVESTOR,
                investor.getInvestorId(),
                null
        );
        if (!db.insertUserAccount(account)) {
            db.deleteInvestor(investor.getInvestorId());
            throw new IllegalStateException("Failed to create user account.");
        }
        db.updateInvestorPasswordHash(investor.getInvestorId(), hash);
        db.insertAuditLog(account.getUserId(), account.getUsername(), UserRole.INVESTOR,
                "REGISTER_INVESTOR", investor.getInvestorId(), "ALLOWED");
        return account;
    }

    public UserAccount createFundCompanyAccount(String username, String rawPassword, String companyName) {
        requirePermission(Permission.MANAGE_USERS);
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("Username cannot be empty.");
        }
        String normalized = username.trim().toLowerCase();
        if (rawPassword == null || rawPassword.length() < 4) {
            throw new IllegalArgumentException("Password must be at least 4 characters.");
        }
        if (db.getUserByUsername(normalized) != null) {
            throw new IllegalArgumentException("Username already exists: " + normalized);
        }
        UserAccount account = new UserAccount(
                db.nextUserId(),
                normalized,
                hashPassword(rawPassword),
                UserRole.FUND_COMPANY,
                null,
                companyName == null || companyName.isBlank() ? "SIP Automator AMC" : companyName.trim()
        );
        db.insertUserAccount(account);
        return account;
    }

    public List<UserAccount> getAllUsers() {
        requirePermission(Permission.MANAGE_USERS);
        return db.getAllUsers();
    }

    public List<String> getRecentAuditLogs(int limit) {
        requirePermission(Permission.MANAGE_USERS);
        return db.getRecentAuditLogs(limit);
    }

    public boolean setUserActive(String userId, boolean active) {
        requirePermission(Permission.MANAGE_USERS);
        UserAccount current = requireAuthenticated();
        if (current.getUserId().equals(userId) && !active) {
            throw new IllegalArgumentException("Cannot deactivate the currently logged-in account.");
        }
        return db.updateUserActive(userId, active);
    }

    // ── Authorization checks ──

    public UserAccount requireAuthenticated() {
        UserAccount user = SESSION.get();
        if (user == null) {
            throw new AccessControlException("Authentication required. Please login first.");
        }
        return user;
    }

    public boolean hasPermission(Permission permission) {
        UserAccount user = SESSION.get();
        return user != null && Permission.forRole(user.getRole()).contains(permission);
    }

    public void requirePermission(Permission permission) {
        UserAccount user = requireAuthenticated();
        if (!Permission.forRole(user.getRole()).contains(permission)) {
            db.insertAuditLog(user.getUserId(), user.getUsername(), user.getRole(),
                    "PERM_" + permission.name(), permission.name(), "DENIED");
            throw new AccessControlException(
                    "Access denied: " + user.getRole().getDisplayName()
                            + " does not have permission [" + permission + "]."
            );
        }
    }

    public void requireRole(UserRole role) {
        UserAccount user = requireAuthenticated();
        if (user.getRole() != role) {
            db.insertAuditLog(user.getUserId(), user.getUsername(), user.getRole(),
                    "REQUIRE_ROLE", role.name(), "DENIED");
            throw new AccessControlException(
                    "Access denied: Requires role " + role.getDisplayName()
                            + " (logged in as " + user.getRole().getDisplayName() + ")."
            );
        }
    }

    /**
     * Fund Company can access any investor's scope; an Individual Investor can only access their own investorId.
     */
    public void requireInvestorAccess(String targetInvestorId) {
        UserAccount user = requireAuthenticated();
        if (user.isFundCompany()) {
            return;
        }
        if (user.isInvestor()) {
            if (user.getInvestorId() != null && user.getInvestorId().equals(targetInvestorId)) {
                return;
            }
            db.insertAuditLog(user.getUserId(), user.getUsername(), user.getRole(),
                    "INVESTOR_ACCESS", targetInvestorId, "DENIED");
            throw new AccessControlException(
                    "Access denied: Investor [" + user.getInvestorId()
                            + "] cannot access records for [" + targetInvestorId + "]."
            );
        }
        throw new AccessControlException("Access denied for role: " + user.getRole());
    }

    public static String hashPassword(String rawPassword) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(rawPassword.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }
}
