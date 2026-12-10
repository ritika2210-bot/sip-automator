# 07 — TaxService

> **File:** `src/service/TaxService.java`
> **Depends on:** `DataStore`, `CapitalGain`

---

## 🤔 WHAT is it?

`TaxService` is the **tax calculator and reporter** for the system.

It reads all `CapitalGain` records (created by `RedemptionService`) and answers questions like:
- How much total profit did this investor make from selling funds?
- How much tax do they owe?
- How much is STCG vs LTCG?

It does **not compute** capital gains — that's `RedemptionService`'s job. `TaxService` only **reads and reports** pre-computed gains.

---

## ❓ WHY do we need it?

Capital gains tax in India is different depending on:
- **What type of fund** (equity vs debt)
- **How long** it was held (short-term vs long-term)

| Type | Holding | Tax Rate |
|------|---------|----------|
| Equity STCG | < 1 year | **20%** flat |
| Equity LTCG | ≥ 1 year | **12.5%** on gain above ₹1.25L |
| Debt STCG | < 3 years | **30%** (income slab) |
| Debt LTCG | ≥ 3 years | **20%** with indexation |

Investors need to know their tax liability **before filing ITR** (Income Tax Return). This service generates that report.

---

## ⚙️ HOW does each method work?

---

### `getTotalGain(String investorId)`

**What it does:** Sums up `gainAmount` across all capital gain records for this investor.

```java
double gain = taxService.getTotalGain("INV001");
// = ₹67.45 (from redemption example)
```

---

### `getSTCGAmount(String investorId)`

**What it does:** Filters for gains where `gainType == STCG` and sums them up.

```java
double stcg = taxService.getSTCGAmount("INV001");
// Short-term gains (equity held < 1 year, or debt held < 3 years)
```

---

### `getLTCGAmount(String investorId)`

**What it does:** Filters for gains where `gainType == LTCG` and sums them up.

```java
double ltcg = taxService.getLTCGAmount("INV001");
// Long-term gains (equity ≥ 1 year, or debt ≥ 3 years)
```

---

### `getTotalTaxLiability(String investorId)`

**What it does:** Sums up `taxAmount` across all capital gain records.

> Remember: `taxAmount` is already computed inside the `CapitalGain` constructor by `RedemptionService`. `TaxService` just adds them up.

```java
double tax = taxService.getTotalTaxLiability("INV001");
// = ₹13.49
```

---

### `printTaxReport(String investorId)`

**What it does:** Prints the full capital gains tax report.

```
═══════════════════════════════════════════════════════
  CAPITAL GAINS TAX REPORT — Investor: INV001
═══════════════════════════════════════════════════════
  GAIN DETAILS:
    [CG001] Fund: F001 | STCG (EQUITY_STCG) | Gain: ₹67.45 | Tax Rate: 20.0% | Tax: ₹13.49 | Holding: 150 days
───────────────────────────────────────────────────────
  STCG Total     : ₹67.45
  LTCG Total     : ₹0.00
  Total Gains    : ₹67.45
  Total Tax Owed : ₹13.49

  TAX REFERENCE:
  Equity STCG : 20%   (held < 1 year)
  Equity LTCG : 12.5% above ₹1.25L (held ≥ 1 year)
  Debt STCG   : 30%   (held < 3 years)
  Debt LTCG   : 20%   (held ≥ 3 years, with indexation)
═══════════════════════════════════════════════════════
```

---

## 🔢 Tax Computation Logic (inside `CapitalGain.java`)

This is set up in `CapitalGain`'s constructor, not in TaxService. But it's worth understanding here:

**Equity LTCG (the most complex):**
```
Exemption limit = ₹1,25,000 per year
Taxable amount  = MAX(0, gain − ₹1,25,000)
Tax             = taxable × 12.5%

Example:
  Gain = ₹2,00,000
  Taxable = ₹2,00,000 − ₹1,25,000 = ₹75,000
  Tax = ₹75,000 × 12.5% = ₹9,375
```

**Equity STCG:**
```
Tax = gain × 20%
```

**Debt STCG:**
```
Tax = gain × 30%  (approximation of income slab)
```

**Debt LTCG:**
```
Tax = gain × 20%  (with indexation, simplified here)
```

---

## 🔁 Summary Flow

```
Investor redeems → RedemptionService creates CapitalGain → stored in DataStore
                                                                    │
taxService.printTaxReport("INV001")                                 │
        │                                                           │
        ▼                                                           │
   ds.getGainsByInvestor("INV001") ◄────────────────────────────────┘
        │
        ▼
   Sum up: totalGain, stcg, ltcg, taxAmount
        │
        ▼
   Print formatted report ✅
```

> **Real-world parallel:** This is what Zerodha's Tax P&L report shows — a consolidated view of all your capital gains and estimated tax for the financial year. Used when filing ITR Schedule CG (Capital Gains).
