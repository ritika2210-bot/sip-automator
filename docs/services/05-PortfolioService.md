# 05 — PortfolioService

> **File:** `src/service/PortfolioService.java`
> **Depends on:** `DataStore`, `TransactionService`, `Portfolio`, `Fund`, `Investor`

---

## 🤔 WHAT is it?

`PortfolioService` answers the most important question an investor asks:

> **"How much is my investment worth RIGHT NOW?"**

It builds a live **portfolio snapshot** for an investor — showing every fund they hold, how many units, what it's worth today, and how much profit or loss they've made.

---

## ❓ WHY do we need it?

The portfolio is not stored directly — it has to be **computed on demand** from transaction history:

```
Portfolio Value = Σ (units held in each fund × that fund's current NAV)
```

This is computed fresh every time because:
- NAV changes every day
- New SIP installments may have been processed
- Units may have been sold (redemptions)

`PortfolioService` pulls together data from `TransactionService` (units held) and `DataStore` (current NAV) to produce this live view.

---

## ⚙️ HOW does each method work?

---

### `buildPortfolio(String investorId)`

**What it does:** The core engine — builds a `Portfolio` object from scratch.

**Step-by-step:**
1. Validates investor exists
2. Loops through **every fund** in the system
3. For each fund, asks `txnService.getTotalUnitsHeld(investorId, fundId)`
4. If units > 0 → creates a `Holding` entry
5. Sets current NAV from the fund's live price
6. Returns complete `Portfolio` object

```java
Portfolio p = portfolioService.buildPortfolio("INV001");

// p now contains:
// Holding: HDFC Top 100 | 10.2857 units | Avg NAV ₹972.26 | Current ₹985.75
// Holding: HDFC Short Term Debt | 236.84 units | Avg NAV ₹8.44 | Current ₹25.60
```

---

### How `Portfolio.Holding` is built

Inside `Portfolio`, each `Holding` tracks:

| Field | Meaning |
|-------|---------|
| `totalUnits` | How many units currently held |
| `averageBuyNAV` | Weighted average cost per unit |
| `currentNAV` | Today's market price per unit |
| `investedAmount` | Total ₹ put in |
| `getCurrentValue()` | `units × currentNAV` |
| `getGainLoss()` | `currentValue − investedAmount` |
| `getReturnPercent()` | `(gainLoss ÷ investedAmount) × 100` |

**Example calculation:**
```
Invested: ₹10,000 (2 installments of ₹5000)
Units held: 10.2857
Current NAV: ₹1012.30
Current Value: 10.2857 × 1012.30 = ₹10,413.56
Gain: ₹10,413.56 − ₹10,000 = ₹413.56 (+4.14%)
```

---

### `printPortfolio(String investorId)`

**What it does:** Calls `buildPortfolio()` and prints a formatted view.

```
═══════════════════════════════════════════════════════
  PORTFOLIO SNAPSHOT — Ritika Sharma
═══════════════════════════════════════════════════════
  Fund: HDFC Top 100 (F001) | Units: 10.2857 | Avg NAV: ₹972.26
  | Current NAV: ₹985.75 | Invested: ₹10,000 | Value: ₹10,138.86 | P&L: ₹+138.86
  Fund: HDFC Short Term Debt (F003) | Units: 236.84 | ...
───────────────────────────────────────────────────────
  Total Invested : ₹14,000.00
  Current Value  : ₹16,138.86
  Overall P&L    : ₹+2,138.86
═══════════════════════════════════════════════════════
```

---

### `printDiversification(String investorId)`

**What it does:** Shows what percentage of the portfolio is in each fund and each type.

**Why it matters:** A well-diversified portfolio reduces risk. If 95% of your money is in one fund, that's dangerous.

```
═══════════════════════════════════════════════════════
  DIVERSIFICATION — INV001
═══════════════════════════════════════════════════════
  HDFC Top 100               [EQUITY]  63.4%
  HDFC Short Term Debt       [DEBT]    36.6%

  Total Portfolio Value : ₹16,138.86
═══════════════════════════════════════════════════════
```

---

## 🔁 Summary Flow

```
portfolioService.printPortfolio("INV001")
        │
        ▼
   buildPortfolio("INV001")
        │
        for each Fund in DataStore:
        │
        ▼
   txnService.getTotalUnitsHeld("INV001", fundId)
   txnService.getTotalInvested("INV001", fundId)
        │
        ▼
   Create Holding → set currentNAV from fund
        │
        ▼
   Add Holding to Portfolio
        │
        ▼
   Print formatted table ✅
```

> **Real-world parallel:** This is what you see on Groww, Zerodha, or Kuvera when you open the "Portfolio" tab — a live computed view of your holdings.
