package enums;

/**
 * UserRole — defines the two access roles in SIP Automator.
 */
public enum UserRole {
    FUND_COMPANY("Fund Company (AMC)"),
    INVESTOR("Individual Investor");

    private final String displayName;

    UserRole(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
