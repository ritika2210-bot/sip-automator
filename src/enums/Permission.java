package enums;

import java.util.EnumSet;
import java.util.Set;

/**
 * Permission — fine-grained capabilities granted to each UserRole.
 */
public enum Permission {
    MANAGE_FUNDS,
    VIEW_FUNDS,
    MANAGE_ALL_INVESTORS,
    MANAGE_USERS,
    VIEW_OWN_PROFILE,
    UPDATE_OWN_PROFILE,
    PROCESS_ALL_SIPS,
    MANAGE_SCHEDULER,
    MANAGE_OWN_SIPS,
    REDEEM_OWN_UNITS,
    VIEW_OWN_REPORTS,
    VIEW_ALL_REPORTS;

    private static final Set<Permission> FUND_COMPANY_PERMISSIONS = EnumSet.of(
            MANAGE_FUNDS,
            VIEW_FUNDS,
            MANAGE_ALL_INVESTORS,
            MANAGE_USERS,
            VIEW_OWN_PROFILE,
            UPDATE_OWN_PROFILE,
            PROCESS_ALL_SIPS,
            MANAGE_SCHEDULER,
            MANAGE_OWN_SIPS,
            REDEEM_OWN_UNITS,
            VIEW_OWN_REPORTS,
            VIEW_ALL_REPORTS
    );

    private static final Set<Permission> INVESTOR_PERMISSIONS = EnumSet.of(
            VIEW_FUNDS,
            VIEW_OWN_PROFILE,
            UPDATE_OWN_PROFILE,
            MANAGE_OWN_SIPS,
            REDEEM_OWN_UNITS,
            VIEW_OWN_REPORTS
    );

    public static Set<Permission> forRole(UserRole role) {
        if (role == null) return EnumSet.noneOf(Permission.class);
        return switch (role) {
            case FUND_COMPANY -> FUND_COMPANY_PERMISSIONS;
            case INVESTOR     -> INVESTOR_PERMISSIONS;
        };
    }
}
