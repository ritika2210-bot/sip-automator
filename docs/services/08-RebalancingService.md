# 08 — RebalancingService

> **File:** `src/service/RebalancingService.java`
> **Depends on:** `DataStore`, `TransactionService`, `RiskProfile`, `Fund`, `RebalanceAction`

---

## 🤔 WHAT is it?

`RebalancingService` is the **portfolio advisor** of the system.

Over time, some funds grow faster than others. If an investor started with 70% equity and 30% debt, after a bull market their equity may have grown to 85%. This breaks their intended risk strategy.

**Rebalancing** means bringing the portfolio back to the target allocation by:
- **Selling** over-allocated assets
- **Buying** under-allocated assets
- **Holding** assets within the acceptable range

---

## ❓ WHY do we need it?

An investor's `RiskProfile` says:
> "I want 75% equity and 25% debt"

But their actual portfolio might be:
> "Currently: 88% equity and 12% debt"

Without rebalancing:
- Portfolio drifts away from the investor's risk tolerance
- They become unknowingly over-exposed to volatile assets

`RebalancingService` **detects this drift** and suggests corrective actions.

---

## ⚙️ HOW does each method work?

---

### `analysePortfolio(String investorId)`

**What it does:** Compares actual allocation vs target from risk profile.

**Step-by-step:**

**Step 1 — Compute current allocation**
```
For each fund the investor holds:
   get units held (from txnService)
   compute current value = units × currentNAV

   if fund is EQUITY or HYBRID → add to equityValue
   if fund is DEBT or LIQUID   → add to debtValue

totalValue = equityValue + debtValue
```

**Step 2 — Get target allocation from RiskProfile**
```java
RiskProfile rp = investor.getRiskProfile();
double targetEquity = rp.getEquityPercent();  // e.g., 75
double targetDebt   = rp.getDebtPercent();    // e.g., 25
```

**Step 3 — Compare and decide action**
```
threshold = 5% (acceptable deviation)

if currentEquity% > targetEquity% + 5%  → SELL equity
if currentEquity% < targetEquity% - 5%  → BUY equity
else                                     → HOLD equity

Same logic for debt.
```

**Step 4 — Return list of `RebalanceSuggestion` objects**

---

### `RebalanceSuggestion` (inner class)

Each suggestion contains:
```
assetClass      → "EQUITY" or "DEBT"
currentPercent  → actual % in portfolio right now
targetPercent   → what risk profile says it should be
deviation       → current − target (+ means over, − means under)
action          → BUY / SELL / HOLD
reason          → human-readable explanation
```

---

### Example — full analysis

```
Investor: INV001 (Ritika)
Risk Profile: HIGH → target 75% equity, 25% debt

Holdings:
  HDFC Top 100 (EQUITY):         10.2857 units × ₹985.75  = ₹10,138.86
  HDFC Short Term Debt (DEBT):   236.84 units  × ₹25.60   = ₹6,063.10

Total value: ₹16,201.96
Equity %:    10,138.86 ÷ 16,201.96 × 100 = 62.6%
Debt %:      6,063.10  ÷ 16,201.96 × 100 = 37.4%

Target equity = 75%, current = 62.6% → deviation = −12.4% → BUY equity
Target debt   = 25%, current = 37.4% → deviation = +12.4% → SELL debt
```

**Output:**
```
  EQUITY | Current:  62.6% | Target:  75.0% | Dev: -12.4% | BUY  — Under-allocated by 12.4%
  DEBT   | Current:  37.4% | Target:  25.0% | Dev: +12.4% | SELL — Over-allocated by 12.4%
```

---

### `printRebalanceReport(String investorId)`

**What it does:** Calls `analysePortfolio()` and prints a formatted report.

```
═══════════════════════════════════════════════════════
  REBALANCING REPORT — Investor: INV001
═══════════════════════════════════════════════════════
  EQUITY | Current:  62.6% | Target:  75.0% | Dev: -12.4% | BUY  — Under-allocated by 12.4%
  DEBT   | Current:  37.4% | Target:  25.0% | Dev: +12.4% | SELL — Over-allocated by 12.4%
═══════════════════════════════════════════════════════
```

---

## 🔁 Summary Flow

```
rebalanceSvc.analysePortfolio("INV001")
        │
        ▼
   investor.getRiskProfile() → target equity%, debt%
        │
        for each Fund:
        ▼
   txnService.getTotalUnitsHeld() → units
   units × fund.currentNAV → value
   bucket into equity or debt
        │
        ▼
   compute actual equity%, debt%
        │
        ▼
   compare vs target with ±5% threshold
        │
        ▼
   return List<RebalanceSuggestion> with BUY/SELL/HOLD ✅
```

> **Real-world parallel:** This is what robo-advisors like ET Money's SmartSwitch or Scripbox's auto-rebalancing does — they periodically check your allocation and suggest or auto-execute rebalancing trades.
