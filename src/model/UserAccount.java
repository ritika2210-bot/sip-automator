package model;

import enums.UserRole;

/**
 * UserAccount — login credentials and role-based access identity.
 */
public class UserAccount {

    private String   userId;
    private String   username;
    private String   passwordHash;
    private UserRole role;
    private String   investorId;   // Non-null when role == INVESTOR
    private String   companyName;  // Non-null when role == FUND_COMPANY
    private boolean  active;
    private String   createdAt;

    public UserAccount() {
        this.active = true;
    }

    public UserAccount(String userId, String username, String passwordHash,
                       UserRole role, String investorId, String companyName) {
        this.userId       = userId;
        this.username     = username;
        this.passwordHash = passwordHash;
        this.role         = role;
        this.investorId   = investorId;
        this.companyName  = companyName;
        this.active       = true;
    }

    public String   getUserId()       { return userId;       }
    public String   getUsername()     { return username;     }
    public String   getPasswordHash() { return passwordHash; }
    public UserRole getRole()         { return role;         }
    public String   getInvestorId()   { return investorId;   }
    public String   getCompanyName()  { return companyName;  }
    public boolean  isActive()        { return active;       }
    public String   getCreatedAt()    { return createdAt;    }

    public void setUserId(String userId)             { this.userId       = userId;       }
    public void setUsername(String username)         { this.username     = username;     }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public void setRole(UserRole role)               { this.role         = role;         }
    public void setInvestorId(String investorId)     { this.investorId   = investorId;   }
    public void setCompanyName(String companyName)   { this.companyName  = companyName;  }
    public void setActive(boolean active)            { this.active       = active;       }
    public void setCreatedAt(String createdAt)       { this.createdAt    = createdAt;    }

    public boolean isFundCompany() {
        return role == UserRole.FUND_COMPANY;
    }

    public boolean isInvestor() {
        return role == UserRole.INVESTOR;
    }

    @Override
    public String toString() {
        String scope = isInvestor()
                ? "Investor=" + investorId
                : "Company=" + (companyName != null ? companyName : "AMC");
        return String.format("[%s] %-14s | %-12s | %s | Active: %s",
                userId, username, role.name(), scope, active ? "Yes" : "No");
    }
}
