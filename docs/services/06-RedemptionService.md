# 06 — RedemptionService

> **File:** `src/service/RedemptionService.java`
> **Depends on:** `DataStore`, `TransactionService`, `Redemption`, `CapitalGain`, `TaxCategory`

---

## 🤔 WHAT is it?

`RedemptionService` handles **fund withdrawals** — when an investor wants to sell their units and get money back.

It is the most **complex service** in the system because a single redemption triggers a chain of events:
1. Validate the investor can redeem (has enough units)
2. Create a `Redemption` record
3. Create a `SELL` transaction
4. **Auto-compute capital gain** (profit made on the sale)
5. Store the capital gain (later used by TaxService)

---

## ❓ WHY do we need it?

Redemption is not just "give money back." In mutual funds:
- You can redeem **by units** ("sell exactly 10 units")
- Or redeem **by amount** ("give me ₹5000 worth")
- The system must check you **actually hold** enough units
- The profit from the sale is **taxable** — and the tax depends on how long you held the investment

This service handles all of that in one transaction.

---

## ⚙️ HOW does each method work?

---

### `redeemByUnits(investorId, fundId, units, date)`

**What it does:** Sells a specific number of units.

```java
redemptionService.redeemByUnits("INV001", "F001", 5.0, "2024-06-01");
// Sells 5 units of HDFC Top 100 at current NAV ₹985.75
// Amount credited: 5 × 985.75 = ₹4,928.75
```

---

### `redeemByAmount(investorId, fundId, amount, date)`

**What it does:** Sells enough units to get a specific rupee amount.

```java
redemptionService.redeemByAmount("INV001", "F001", 5000.0, "2024-06-01");
// Need ₹5000, NAV = ₹985.75
// Units to sell = 5000 ÷ 985.75 = 5.0724 units
```

---

### `processRedemption(...)` — the internal engine

Both public methods call this. Here's the full step-by-step:

**Step 1 — Validate**
```
investor exists? ✅
fund exists? ✅
units to sell ≤ units held? ✅ (else ❌ Insufficient units)
```

**Step 2 — Create Redemption record**
```java
Redemption redemption = new Redemption("RED001", "INV001", "F001", 5.0, "2024-06-01");
redemption.process(nav);  // fills redeemedUnits, redeemedAmount, navAtRedemption
```

**Step 3 — Record SELL transaction**
```java
txnService.recordTransaction("INV001", "F001", null,
    TransactionType.SELL, 4928.75, 985.75, "2024-06-01");
```

**Step 4 — Compute Capital Gain** (automatically triggered)

---

### `computeCapitalGain(...)` — auto-triggered

**What it does:** Calculates how much profit was made and what tax applies.

**Step-by-step:**
1. Gets all BUY transactions for investor + fund
2. Computes **weighted average buy NAV**:
   ```
   avgBuyNAV = total amount invested ÷ total units bought
             = ₹10,000 ÷ 10.2857 = ₹972.26
   ```
3. Computes **holding period** in days (from first buy to sell date)
4. Determines **TaxCategory** based on fund type + holding days:
   - EQUITY + held < 365 days → `EQUITY_STCG`
   - EQUITY + held ≥ 365 days → `EQUITY_LTCG`
   - DEBT + held < 1095 days → `DEBT_STCG`
   - DEBT + held ≥ 1095 days → `DEBT_LTCG`
5. Creates a `CapitalGain` object (which auto-computes tax inside its constructor)

---

### Example — full redemption trace

```
Investor INV001 redeems 5 units from F001 on 2024-06-01

NAV today         = ₹985.75
Sale value        = 5 × ₹985.75 = ₹4,928.75

Average buy NAV   = ₹972.26
Cost basis        = 5 × ₹972.26 = ₹4,861.30

Gain              = ₹4,928.75 − ₹4,861.30 = ₹67.45

Holding period    = ~150 days (< 365)
Tax category      = EQUITY_STCG → 20% flat
Tax amount        = ₹67.45 × 20% = ₹13.49

CapitalGain saved to DataStore ✅
```

---

## 🔁 Summary Flow

```
redeemByUnits("INV001", "F001", 5.0, "2024-06-01")
        │
        ▼
   Validate investor + fund + units ≤ held
        │
        ▼
   redemption.process(nav)   → fills amounts
        │
        ├──► ds.addRedemption(redemption)
        │
        ├──► txnService.recordTransaction(SELL, ...)
        │
        └──► computeCapitalGain(...)
                    │
                    ▼
               avgBuyNAV + holdingDays + taxCategory
                    │
                    ▼
               new CapitalGain(...)  → auto-computes tax
                    │
                    ▼
               ds.addCapitalGain(cg) ✅
```

> **Real-world parallel:** When you click "Redeem" on Groww, it validates your holdings, sends a redemption request to the AMC, and the AMC's system logs the transaction and computes your capital gain automatically.
