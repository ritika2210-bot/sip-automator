# 04 — SIPService

> **File:** `src/service/SIPService.java`
> **Depends on:** `DataStore`, `TransactionService`, `SIP`, `Fund`, `SIPStatus`

---

## 🤔 WHAT is it?

`SIPService` is the **heart of the entire application**.

SIP stands for **Systematic Investment Plan** — it's a commitment to invest a fixed amount every month into a specific mutual fund. This service:
- Creates SIP plans for investors
- Processes monthly deductions (installments)
- Manages SIP lifecycle (pause, resume, cancel, modify)
- Shows SIP status and performance

---

## ❓ WHY do we need it?

A SIP is not just a data record — it's a **contract** with real rules:
- Minimum investment is ₹500
- Debit day must be between 1 and 28
- A paused SIP can't be processed
- Each installment generates exactly one transaction
- When all planned installments are paid, status changes to COMPLETED

Without `SIPService`, this logic would need to be duplicated everywhere. With it, all these rules live in **one place**.

---

## ⚙️ HOW does each method work?

---

### `createSIP(...)`

**What it does:** Validates and registers a new SIP plan.

**Validations:**
1. Investor must exist in DataStore
2. Fund must exist and be active
3. Monthly amount ≥ ₹500 (SEBI minimum)
4. SIP day between 1 and 28 (day 29–31 doesn't exist in all months)

```java
SIP sip = sipService.createSIP(
    "INV001",   // investorId
    "F001",     // fundId
    5000.0,     // ₹5000/month
    5,          // deduct on 5th of every month
    "2024-01-05", // start date
    null,       // no end date (open-ended)
    0           // 0 = unlimited installments
);
// ✅ SIP created: [SIP006] Fund: F001 | ₹5000.0/mo | Day 5 | Status: ACTIVE
```

---

### `processInstallment(String sipId, String date)`

**What it does:** This is the **monthly engine** — runs one month's SIP payment.

**Step-by-step:**
1. Fetches the SIP by ID
2. Checks SIP status is ACTIVE (throws if PAUSED/CANCELLED)
3. Fetches the linked Fun to get current NAV
4. Calls `sip.recordInstallment(nav)` → updates units, invested amount, count
5. Calls `txnService.recordTransaction(...)` → creates a BUY transaction record
6. If `paidInstallments == totalInstallments` → auto-marks SIP as COMPLETED

```java
sipService.processInstallment("SIP001", "2024-03-05");
// ✅ Installment processed for SIP001
//    Units bought: 4.9393 @ NAV ₹1012.30
```

**What happens inside `sip.recordInstallment(nav)`?**
```
units  = ₹5000 ÷ ₹1012.30 = 4.9393
totalUnits    += 4.9393   → now 15.2250
totalInvested += 5000     → now ₹15,000
paidInstallments = 3
```

---

### `processAllActiveSIPs(String date)`

**What it does:** Loops through ALL SIPs in the system and processes each active one.

**Used for:** Simulating a **monthly batch job** — in real AMCs, this runs at midnight on each investor's SIP date.

```java
sipService.processAllActiveSIPs("2024-05-01");
// 📅 Processing all active SIPs for date: 2024-05-01
// ✅ Installment processed for SIP001...
// ✅ Installment processed for SIP002...
// ✅ Processed 5 SIP installments.
```

If one SIP fails (e.g., fund is inactive), it **doesn't crash the whole run** — it logs the error and continues.

---

### `pauseSIP(String sipId)`

**What it does:** Sets SIP status to `PAUSED`.

**When to use:** Investor is temporarily unable to pay (medical emergency, job loss, etc.).

```java
sipService.pauseSIP("SIP001");
// ⏸️  SIP paused: SIP001
```

After pausing, `processInstallment("SIP001", ...)` will throw:
```
❌ SIPService is not active (status: PAUSED)
```

---

### `resumeSIP(String sipId)`

**What it does:** Checks SIP is PAUSED, then sets it back to ACTIVE.

```java
sipService.resumeSIP("SIP001");
// ▶️  SIP resumed: SIP001
```

---

### `cancelSIP(String sipId)`

**What it does:** Sets status to CANCELLED — permanently stopped.

> Note: Once cancelled, it cannot be resumed. The investor must create a new SIP.

---

### `modifySIPAmount(String sipId, double newAmount)`

**What it does:** Changes the monthly deduction amount.

**Validates:** New amount must still be ≥ ₹500.

```java
sipService.modifySIPAmount("SIP001", 7500.0);
// ✅ SIP SIP001 amount updated to ₹7500.0
```

---

### `printSIPSummary(String investorId)`

**What it does:** Shows all SIPs for an investor with real-time P&L.

```
═══════════════════════════════════════
  SIP SUMMARY — Investor: INV001
═══════════════════════════════════════
  [SIP001] Fund: F001 | ₹5000/mo | Paid: 3 | Invested: ₹15000 | Units: 15.2250 | ACTIVE
    Current Value: ₹15,467.33 | Gain/Loss: ₹+467.33
  [SIP002] Fund: F003 | ₹2000/mo | Paid: 3 | Invested: ₹6000  | Units: 236.84 | ACTIVE
    Current Value: ₹6,063.10 | Gain/Loss: ₹+63.10
═══════════════════════════════════════
```

---

## 🔁 Summary Flow

```
Monthly Batch → processAllActiveSIPs("2024-05-01")
        │
        for each ACTIVE SIP:
        │
        ▼
   Get current NAV from Fund object
        │
        ▼
   sip.recordInstallment(nav)
   ├─ units += amount ÷ nav
   ├─ totalInvested += amount
   └─ paidInstallments++
        │
        ▼
   txnService.recordTransaction(BUY, amount, nav, date)
        │
        ▼
   Transaction saved ✅ | SIP updated ✅
```

> **Real-world parallel:** This is exactly what happens on your SIP date — your bank auto-debits the amount, the AMC allocates units at that day's NAV, and CAMS records the transaction.
