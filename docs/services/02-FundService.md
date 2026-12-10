# 02 — FundService

> **File:** `src/service/FundService.java`
> **Depends on:** `DataStore`, `Fund`, `NAVHistory`, `FundType`, `RiskLevel`

---

## 🤔 WHAT is it?

`FundService` manages all **mutual fund data** in the system.

A mutual fund is the investment product that investors put money into. Each fund has:
- A name and fund house (e.g., HDFC Top 100 by HDFC AMC)
- A type (Equity, Debt, Hybrid, Liquid)
- A **NAV (Net Asset Value)** — the price of one unit today

This service handles:
- Adding new funds to the system
- Updating a fund's NAV (which changes daily in real life)
- Filtering funds by type or risk level
- Keeping NAV history for each fund

---

## ❓ WHY do we need it?

**NAV is crucial.** Every SIP installment calculation, every portfolio valuation, every redemption depends on the current NAV.

Without `FundService`:
- NAV updates would have no validation
- NAV history wouldn't be recorded
- Funds couldn't be filtered by type for display

This service is the **single source of truth for fund data**.

---

## ⚙️ HOW does each method work?

---

### `addFund(Fund fund)`

**What it does:** Validates and registers a new fund.

**Checks:**
1. Fund name is not blank
2. NAV is a positive number (can't be 0 or negative)

```java
Fund f = new Fund("F006", "Mirae Asset Large Cap", "Mirae AMC",
                  FundType.EQUITY, RiskLevel.HIGH, 92.50, 0.55, "2008-04-01");
fundService.addFund(f);
// ✅ Fund added: [F006] Mirae Asset Large Cap | EQUITY | NAV: ₹92.50
```

---

### `getFundById(String fundId)`

**What it does:** Fetches a Fund object by its ID. Throws if not found.

**Why it's important:** Almost every other service (SIPService, RedemptionService, etc.) calls this before doing any work. It prevents null pointer errors downstream.

---

### `getAllActiveFunds()`

**What it does:** Returns only funds where `isActive = true`.

**Why:** Funds can be closed/discontinued. Investors shouldn't be able to start new SIPs in a closed fund. This filter ensures only live funds are shown.

---

### `getFundsByType(FundType type)`

**What it does:** Filters all active funds by their type.

**Usage scenario:** When an investor with a LOW risk profile browses funds, the app shows only `DEBT` and `LIQUID` funds.

```java
List<Fund> debtFunds = fundService.getFundsByType(FundType.DEBT);
// Returns: [F003] HDFC Short Term Debt, ...
```

---

### `getFundsByRisk(RiskLevel risk)`

Similar to above — filters by risk level.

```java
List<Fund> lowRiskFunds = fundService.getFundsByRisk(RiskLevel.LOW);
// Useful for suggesting safe funds to conservative investors
```

---

### `updateNAV(String fundId, double newNAV, String date)`

**What it does:** This is one of the most important methods.

**Step-by-step:**
1. Validates NAV > 0
2. Fetches the Fund object
3. Updates `fund.currentNAV` with the new value
4. **Also records this NAV in NAVHistory** with the date

```java
fundService.updateNAV("F001", 1020.50, "2024-05-01");
// ✅ NAV updated for F001 → ₹1020.50 on 2024-05-01
// Also stored: NAVHistory("NAV012", "F001", "2024-05-01", 1020.50)
```

**Why record history?**
In a real app, NAV history is used to:
- Calculate returns over time
- Show performance charts
- Compute accurate holding period for tax

---

### `getNAVHistory(String fundId)`

**What it does:** Returns a list of all `NAVHistory` entries for a fund (every date + NAV pair).

```java
List<NAVHistory> history = fundService.getNAVHistory("F001");
// [NAV001] F001 | 2024-01-05 | ₹960.00
// [NAV002] F001 | 2024-02-05 | ₹985.75
// [NAV003] F001 | 2024-03-05 | ₹1012.30
```

---

### `deactivateFund(String fundId)`

**What it does:** Sets `isActive = false` on the fund.

**Why not delete?** Same reason as investors — existing SIPs and transactions reference this fund. Deleting it would break historical records.

---

### `listAllFunds()` and `printFundDetails()`

Display methods — print formatted fund info to console. Used by the main menu.

---

## 🔁 Summary Flow

```
Admin calls updateNAV("F001", 1020.50, "2024-05-01")
        │
        ▼
   Validate nav > 0
        │
        ▼
   fund.setCurrentNAV(1020.50)         ← updates live price
        │
        ▼
   ds.addNAVHistory(new NAVHistory(...)) ← records in history
```

> **Real-world parallel:** In BSE/NSE, AMCs publish NAV every day at 11 PM. Our `updateNAV()` simulates that daily update.
