# 01 — InvestorService

> **File:** `src/service/InvestorService.java`
> **Depends on:** `DataStore`, `Investor`, `RiskProfile`

---

## 🤔 WHAT is it?

`InvestorService` is the **gatekeeper for all investor-related operations**.

An investor is the most important entity in the system — every SIP, every transaction, every gain belongs to one. This service is responsible for:
- Making sure new investors are **valid before saving**
- Providing a way to **look up, update, and deactivate** investors
- Keeping investor data **clean and consistent**

---

## ❓ WHY do we need it?

Without this service, code for saving investors would be scattered everywhere. For example:
- What if someone registers with a blank name?
- What if two investors use the same email?
- What if someone accidentally passes a 9-digit phone number?

`InvestorService` **centralises all these checks** so the rest of the app never has to worry about them.

This is called the **Single Responsibility Principle** — one class handles one concern.

---

## ⚙️ HOW does each method work?

---

### `registerInvestor(Investor investor)`

**What it does:** Validates and saves a new investor.

**Step-by-step:**
1. Checks name is not blank
2. Checks email contains `@`
3. Checks phone is exactly 10 digits
4. Checks bank account is not null
5. Loops through existing investors to detect **duplicate emails**
6. If all checks pass → adds to `DataStore`

```java
// Example usage
Investor inv = new Investor("INV004", "Pranavi", "pranavi@gmail.com",
                            "9876543210", address, bank, nominee, "2024-01-01");
investorService.registerInvestor(inv);
// ✅ Investor registered: [INV004] Pranavi | Active: Yes
```

**What goes wrong:**
```java
investor.setEmail("invalidemail");
investorService.registerInvestor(investor);
// ❌ IllegalArgumentException: Invalid email address.
```

---

### `getInvestorById(String investorId)`

**What it does:** Fetches one investor by their ID. Throws an error if not found.

**Why:** Every other part of the system calls this before doing anything with an investor. It's the single safe entry point.

```java
Investor inv = investorService.getInvestorById("INV001");
// Returns the Investor object, or throws if "INV001" doesn't exist
```

---

### `getAllActiveInvestors()`

**What it does:** Returns a filtered list — only investors where `isActive = true`.

**Why:** Deactivated investors should not appear in reports, SIP processing, etc. This filter prevents accidentally processing a closed account.

---

### `updateEmail(String investorId, String newEmail)`

**What it does:**
1. Fetches investor by ID
2. Validates the new email has `@`
3. Updates the email field

```java
investorService.updateEmail("INV001", "newemail@gmail.com");
// ✅ Email updated for INV001 → newemail@gmail.com
```

---

### `updatePhone(String investorId, String newPhone)`

Same pattern as `updateEmail` but validates the phone is exactly 10 digits.

---

### `assignRiskProfile(String investorId, RiskProfile rp)`

**What it does:** Links a `RiskProfile` object to an investor.

**Why:** An investor's risk profile is assessed separately (maybe through a questionnaire). Once assessed, it's attached here. The `RebalancingService` later reads this profile to decide BUY/SELL/HOLD.

```java
RiskProfile rp = new RiskProfile("RP004", RiskLevel.HIGH, 75, 25, 80, "2024-11-01");
investorService.assignRiskProfile("INV001", rp);
```

---

### `deactivateInvestor(String investorId)`

**What it does:** Sets `isActive = false`.

**Why not delete?** In finance, you never delete records. A deactivated investor's history (transactions, gains) must be preserved for auditing.

---

### `printInvestorSummary(String investorId)`

**What it does:** Pretty-prints all investor details to the console.

```
═══════════════════════════════════════
  INVESTOR PROFILE
═══════════════════════════════════════
  ID       : INV001
  Name     : Ritika Sharma
  Email    : ritika@email.com
  ...
═══════════════════════════════════════
```

---

## 🔁 Summary Flow

```
App calls registerInvestor()
        │
        ▼
   Validate fields ──► ❌ throw error if invalid
        │
        ▼
   Check duplicate email
        │
        ▼
   ds.addInvestor(investor) ──► stored in DataStore ✅
```
