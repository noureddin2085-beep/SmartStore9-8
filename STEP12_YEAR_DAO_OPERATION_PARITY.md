> Historical checkpoint document. For the current SmartStore 9.3 source state, see `README.md`, `BUILD_STATUS.md`, and `AUDIT_REPORT_AR.md`.

# Step 12 — Per-year DAO operation parity

## Scope
This checkpoint extends `YearDataDao` with the single-row operations needed by the legacy repository workflows: product lookup/insert/update/delete, invoice numbering and sale insert/delete, purchase insert/delete, expense insert, category insert/delete, supplier lookup/insert/update/delete, customer lookup/insert/update/delete, and cash-entry insert.

All methods operate on the `YearDataDatabase` instance associated with one financial year. The caller must invoke mutations only through `YearDataSession.write { ... }`; reads must use `YearDataSession.read { ... }`. The raw DAO must not be retained outside the callback.

## What this does not claim
- `MainViewModel`, `StoreRepository`, and `FinancialYearManager` are not yet switched to the split databases.
- This is not a production cutover and does not change which database the installed app uses.
- No Room schema version or entity definition was changed in this checkpoint.
- No APK build or Android instrumentation test was run in this environment.

## Safety notes
- `smartstore.db` remains the legacy source and is not modified by this checkpoint.
- Existing year database files are not deleted or recreated.
- Before runtime cutover, repository operations must be ported as complete transactions and tested against closed-year rejection, rollback, invoice numbering, debt balances, stock quantities, backup/restore, and interrupted migration recovery.
