# 📚 SIP Automator — Services Documentation

> This folder contains a **detailed explanation of every service class** in the project.
> Read them in order — each one builds on the previous.

---

## 📋 Reading Order

| # | File | Service | One-line Summary |
|---|------|---------|-----------------|
| 1 | [01-InvestorService.md](./01-InvestorService.md) | `InvestorService` | Manages investor accounts — register, update, deactivate |
| 2 | [02-FundService.md](./02-FundService.md) | `FundService` | Manages mutual fund data and NAV updates |
| 3 | [03-TransactionService.md](./03-TransactionService.md) | `TransactionService` | Records every buy/sell event and calculates units |
| 4 | [04-SIPService.md](./04-SIPService.md) | `SIPService` | The core SIP engine — creates plans and processes monthly payments |
| 5 | [05-PortfolioService.md](./05-PortfolioService.md) | `PortfolioService` | Builds a live snapshot of all holdings and P&L |
| 6 | [06-RedemptionService.md](./06-RedemptionService.md) | `RedemptionService` | Handles fund withdrawals and auto-triggers gain calculation |
| 7 | [07-TaxService.md](./07-TaxService.md) | `TaxService` | Computes STCG/LTCG taxes on all capital gains |
| 8 | [08-RebalancingService.md](./08-RebalancingService.md) | `RebalancingService` | Checks if portfolio matches risk profile and suggests actions |

---

## 🔗 How Services Connect

```
InvestorService ──┐
                  ├──► DataStore (synced with MySQL via DatabaseService)
FundService ──────┤
                  │
TransactionService◄──── SIPService
       │                    │
       │              (uses txnSvc)
       ▼
PortfolioService ◄── uses txnSvc
RedemptionService ◄── uses txnSvc ──► creates CapitalGain
TaxService ◄── reads CapitalGain from DataStore
RebalancingService ◄── uses txnSvc + RiskProfile
```

---

## 💡 The Golden Rule

> **Every service gets `DataStore` injected.** Services never talk to each other directly except through `DataStore`, or when explicitly passed as a constructor argument (like `SIPService` gets `TransactionService`).
