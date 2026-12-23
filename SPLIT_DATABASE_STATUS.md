> Historical checkpoint document. For the current SmartStore 9.3 source state, see `README.md`, `BUILD_STATUS.md`, and `AUDIT_REPORT_AR.md`.

# Split SQLite migration status

## Work started for SmartStore V6.0 / V5.1

The source package contains the initial split-storage architecture:

- `master.db` is intended for financial-year metadata, active-year settings, users, credentials/settings, and administrative audit history.
- `financial_year_<id>.db` is intended for each year's financial records.
- `LegacySplitMigration` copies records from the legacy `smartstore.db`, verifies counts and selected foreign-key-like references, and writes its completion marker only after all year files and master metadata have been copied.
- The legacy `smartstore.db` is not deleted or modified by the migration routine.

## Change made in this work session

The year database schema and migration were missing two important data groups. They now include:

- Customers, including validation that each non-null sale customer reference exists in the same financial year.
- Cash entries, including row-count verification after copying.

The migration also verifies product references in sales and purchases and compares row counts for all eight year-data tables.

## Not complete / do not install as production

The app runtime is still wired to the legacy `AppDatabase` through `MainViewModel`, `FinancialYearManager`, and `StoreRepository`. The migration is not yet safely activated in the UI. The next required work is to route reads/writes through the selected year database, move year/user/security/audit operations to `MasterDatabase`, add an explicit preflight and backup/confirmation flow, and verify read-only enforcement for closed years.

The Android build and device tests have not been run. This environment currently has no Gradle executable, no `gradlew` script or wrapper JAR in the archive, and no Android SDK configured. No production APK should be built from this intermediate source.

## Step 6 — runtime registry foundation

Added `YearDatabaseRegistry` as a fail-closed access boundary for per-year files. It requires the migration completion marker, an existing year record, and an explicit year-to-file mapping before opening a database. Writable access is rejected for closed years. It also supports opening the active year and closing cached database handles. Added missing clear operations for customer and cash-entry rows to support controlled transactional restore paths.

This is **not yet full runtime integration**: `MainViewModel`, `StoreRepository`, and `FinancialYearManager` still use `AppDatabase`. Do not switch normal application traffic to the split databases until those call sites, backup/restore, and year lifecycle operations are migrated together and tested.
