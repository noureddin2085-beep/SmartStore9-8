> Historical checkpoint document. For the current SmartStore 9.3 source state, see `README.md`, `BUILD_STATUS.md`, and `AUDIT_REPORT_AR.md`.

# Step 6 — Runtime registry foundation

## Implemented
- `YearDatabaseRegistry` opens a per-year Room database only after checking the master migration marker, year metadata, and registered file mapping.
- Requests for writable access to a closed year fail closed.
- The registry can open the active year and close cached handles.
- `YearDataDao` now exposes clear operations for customers and cash entries, and a helper to clear all year data inside a caller-owned Room transaction.

## Not yet implemented
- `MainViewModel` still reads and writes through `AppDatabase`.
- `StoreRepository` still uses the unified database.
- `FinancialYearManager` still manages years in the unified database.
- UI flows have not been switched to per-year database flows.
- Backup/restore has not yet been adapted to operate across master + all year database files.

## Safety decision
The old `smartstore.db` remains the active runtime source. The new registry is deliberately not activated globally until all data paths can be switched atomically and validated. No existing user data is deleted or moved by this step.

## Verification
Source inspection only. Android compilation, Room KSP/KAPT validation, APK build, and device tests were not run because the required Gradle wrapper/Android build environment is not available in this workspace.
