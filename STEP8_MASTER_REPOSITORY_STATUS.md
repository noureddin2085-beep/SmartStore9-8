> Historical checkpoint document. For the current SmartStore 9.3 source state, see `README.md`, `BUILD_STATUS.md`, and `AUDIT_REPORT_AR.md`.

# SmartStore V6.0 – Step 8: MasterRepository foundation

## Implemented in source
- Added `MasterRepository` as a single API boundary for financial-year metadata, application settings, user accounts, and administration audit records in `master.db`.
- Added Flow and suspend read APIs for years, users, settings, and audit history.
- Added transactional write APIs for year metadata, settings, users, and audit records.
- Added guarded active-year selection: the target year must exist and must not be closed.
- Ensured users saved through this repository are stored with `PinSecurity.hashIfNeeded`.
- Updated the one-time legacy-to-master copy to hash legacy plaintext PINs before writing users to `master.db`.

## Important limitations
- `MainViewModel`, `FinancialYearManager`, and `StoreRepository` still use `AppDatabase` at runtime.
- `MasterRepository` is a foundation only; no runtime source-of-truth cutover is enabled.
- `YearDatabaseRegistry` still returns a Room database handle; a controlled write-session API is still required to prevent callers bypassing closed-year checks.
- Cross-database year creation/closure remains a recoverable workflow to implement.
- Room schema export/migration policy remains unresolved.

## Safety
- The legacy `smartstore.db` remains the source of truth and is not deleted or rewritten by this step.
- No signing configuration, keystore alias, or signing secrets were changed.
- PINs copied to master.db are hashed using the existing PBKDF2 helper.

## Verification
- Source-level inspection completed for the new repository and migration copy path.
- ZIP integrity checked after packaging.
- Android compilation, instrumentation tests, and device tests were not run in this environment. This step is not an installable release.
