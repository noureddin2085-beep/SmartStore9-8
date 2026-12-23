> Historical checkpoint document. For the current SmartStore 9.3 source state, see `README.md`, `BUILD_STATUS.md`, and `AUDIT_REPORT_AR.md`.

# Step 13 — Versioning and runtime cutover checkpoint

## Change made
- Android `versionCode`: 52 -> 53 (monotonically increasing).
- Android `versionName`: 5.0 -> 5.1.
- The application ID remains `com.smartstore.app`.
- No keystore, alias, password, signing configuration, or GitHub secret name was changed.

## Why runtime cutover is not performed in this checkpoint
The application still constructs `StoreRepository` and `FinancialYearManager` with `AppDatabase`. Their transaction scopes currently cover legacy tables in one Room database. Moving only selected operations to per-year databases would split related writes (stock, sales/purchases, cash, customer/supplier debt) across different databases and would no longer provide the existing atomic transaction guarantee.

`MasterRepository` also documents that it is not yet the source of truth for application call sites. Therefore this checkpoint does not switch normal app traffic to `YearDatabaseRegistry` and does not claim that split databases are live.

## Required before cutover
1. Add a durable, versioned operation journal and explicit migration strategy for existing `master.db` installations.
2. Implement resumable/idempotent coordinators for year creation, closure, stock carry-forward, and restore.
3. Move complete business operations, not individual DAO calls, behind a repository boundary with a defined cross-database recovery policy.
4. Migrate every read/write call site, including ViewModel flows, backup/restore, Excel/PDF exports, and year/password management.
5. Add tests for closed-year rejection, interrupted operations, retries, backup/restore, and data parity.
6. Run Android build and device/instrumentation tests before distributing an APK.

## Verification performed
- Source archive opened and ZIP integrity checked before editing.
- Confirmed this is the single `versionCode`/`versionName` block in `app/build.gradle.kts`.
- Confirmed the project still contains legacy `AppDatabase` call sites in `StoreRepository` and `FinancialYearManager`.
- No Android build or device test was run in this environment; this is a source checkpoint, not a tested APK.
