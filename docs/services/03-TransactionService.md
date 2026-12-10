# 03 — TransactionService

> **File:** `src/service/TransactionService.java`
> **Depends on:** `DataStore`, `Transaction`, `TransactionType`

---

## 🤔 WHAT is it?

`TransactionService` is the **ledger of the system**.

Every single financial event — every rupee invested, every unit bought, every redemption — creates a `Transaction` record. This service:
- Records new transactions
- Queries past transactions
- Calculates how many units an investor currently holds in a fund

Think of it like a **bank statement generator** for mutual funds.

---

## ❓ WHY do we need it?

Without transaction records:
- You can't prove how much was invested
- You can't calculate units held (needed for redemptions)
- You can't compute average buy price (needed for capital gains)
- You have no audit trail

**Three other services depend on TransactionService:**
- `SIPService` → calls it after every installment
- `RedemptionService` → calls it after every withdrawal, reads buys for gain calc
- `PortfolioService` → reads it to build the holding snapshot

It is the **foundation of financial correctness** in this system.

---

## ⚙️ HOW does each method work?

---

### `recordTransaction(...)`

**What it does:** Creates and saves one transaction record.

**Parameters:**
```
investorId    → who is transacting
fundId        → which fund
sipId         → which SIP triggered this (null if manual)
type          → BUY / SELL / DIVIDEND
amount        → ₹ value
nav           → NAV on that date
date          → transaction date yyyy-MM-dd
```

**What it auto-calculates:**
```
units = amount ÷ nav
```

So if you invest ₹5000 when NAV is ₹960:
```
units = 5000 ÷ 960 = 5.2083 units
```

**Example:**
```java
txnService.recordTransaction(
    "INV001", "F001", "SIP001",
    TransactionType.BUY, 5000.0, 985.75, "2024-02-05"
);
// Creates TXN → 5.0774 units bought
```

---

### `getTransactionsByInvestor(String investorId)`

**What it does:** Returns ALL transactions for one investor across all funds.

**Used by:** Main menu's "View Statement" option, TaxService.

```java
List<Transaction> all = txnService.getTransactionsByInvestor("INV001");
// Returns 4 transactions: 2 BUYs in F001, 2 BUYs in F003
```

---

### `getTransactionsByFund(String fundId)`

**What it does:** Returns all transactions in a specific fund (all investors).

**Used by:** Reports that show fund-level activity.

---

### `getBuyTransactions(String investorId, String fundId)`

**What it does:** Returns only `BUY` transactions for a specific investor in a specific fund.

**Why is this special?**

This is used by `RedemptionService` to calculate:
- **Average buy NAV** = total amount ÷ total units bought
- **First buy date** = to determine holding period

```java
List<Transaction> buys = txnService.getBuyTransactions("INV001", "F001");
// TXN001: ₹5000 @ ₹960.00 = 5.2083 units  (2024-01-05)
// TXN002: ₹5000 @ ₹985.75 = 5.0774 units  (2024-02-05)
// Average NAV = 10000 ÷ 10.2857 = ₹972.26
```

---

### `getTotalInvested(String investorId, String fundId)`

**What it does:** Sums up the `amount` of all BUY transactions.

```java
double invested = txnService.getTotalInvested("INV001", "F001");
// = ₹5000 + ₹5000 = ₹10,000
```

**Used by:** `PortfolioService` to show how much was put in.

---

### `getTotalUnitsHeld(String investorId, String fundId)`

**What it does:** This is **critical for redemptions**.

```
Units Held = Total units BOUGHT − Total units SOLD
```

```java
double held = txnService.getTotalUnitsHeld("INV001", "F001");
// Bought: 5.2083 + 5.0774 = 10.2857
// Sold  : 0 (no redemptions yet)
// Held  : 10.2857 units
```

If investor redeems 2 units later:
```
Held = 10.2857 - 2.0 = 8.2857 units
```

---

### `printStatement(String investorId)`

**What it does:** Prints a formatted account statement.

```
═══════════════════════════════════════
  TRANSACTION STATEMENT — INV001
═══════════════════════════════════════
  [TXN001] BUY | Fund: F001 | ₹5000.00 @ NAV ₹960.0000 | Units: 5.2083 | Date: 2024-01-05
  [TXN002] BUY | Fund: F001 | ₹5000.00 @ NAV ₹985.7500 | Units: 5.0774 | Date: 2024-02-05
  ...
═══════════════════════════════════════
```

---

## 🔁 Summary Flow

```
SIPService.processInstallment("SIP001", "2024-03-05")
        │
        ▼
   Gets fund NAV = ₹1012.30
        │
        ▼
   txnService.recordTransaction(
       "INV001", "F001", "SIP001",
       BUY, ₹5000, ₹1012.30, "2024-03-05"
   )
        │
        ▼
   units = 5000 ÷ 1012.30 = 4.9393 units
        │
        ▼
   Transaction saved to DataStore ✅
```

> **Real-world parallel:** This is like CAMS (Computer Age Management Services) — the registrar that records every mutual fund transaction in India.
