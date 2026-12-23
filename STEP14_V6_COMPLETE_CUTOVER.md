> Historical checkpoint document. For the current SmartStore 9.3 source state, see `README.md`, `BUILD_STATUS.md`, and `AUDIT_REPORT_AR.md`.

# Step 14 / V6.0 — Unified cutover package

## Goal
Deliver the split-database runtime, operation journal, and lifecycle coordinator in **one** version (6.0) instead of further intermediate checkpoints.

## Changes
| Area | Detail |
|------|--------|
| versionCode / versionName | 60 / 6.0 |
| MasterDatabase | version 2; entity `OperationJournal`; Migration 1→2 |
| YearLifecycleCoordinator | CLOSE_AND_CARRY stages with durable journal |
| SplitStoreRepository | Year-scoped sale/purchase/expense/product/snapshot |
| AppRuntime | Auto migration + journal resume gate |
| MainViewModel | Dual-mode bind + routed writes + close-year via coordinator |
| YearDataSession | Exposes observe* flows for UI binding |

## Cutover sequence at runtime
1. `MainViewModel.init` → `AppRuntime.ensureReady()`
2. If migration marker absent → `LegacySplitMigration.migrate()` (legacy DB untouched)
3. Resume any `PENDING`/`RUNNING` journal entries
4. `splitReady=true` → UI observes master + year sessions; writes use SplitStoreRepository
5. Close-and-carry uses journaled coordinator

## Not claimed
- Successful Gradle/Android build
- Instrumentation or device tests
- Full restore rewriting every year file from a Snapshot in split mode
- That every minor ViewModel helper already uses split DAOs

## Required verification
See V6.0_PROGRESS.md mandatory checklist.
