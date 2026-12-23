# SmartStore 9.3 — Build and verification status

## Current source candidate
- Baseline received: `SmartStore-6.2-source.zip`.
- Candidate source version: `9.3` (`versionCode=90300`).
- Application ID remains `com.smartstore.app`.
- Permanent signing configuration and GitHub secret names are unchanged.

## Audit and source changes
- Reconciled split-database sale, purchase, cancellation, expense and cash-ledger paths with the legacy repository behavior.
- Added paid-amount bounds and debt allocation across invoice lines.
- Made creation of a new financial-year record, file mapping and journal target atomic in `master.db`.
- Made close-year recovery audit logging idempotent.
- Cancelled stale ViewModel collectors when rebinding or switching financial years.
- Made historical totals react to changes in sales, purchases and expenses across year databases.
- Reworked split restore to stage and verify each year database before an atomic master-metadata switch.
- Reworked split-mode wipe to stage an empty replacement year database, atomically switch master metadata, then remove obsolete year files and clear the inactive legacy database.
- Bounded accepted PBKDF2 work factors and validated salt/hash lengths for financial-year passwords.

## Environment verification
- The supplied ZIP passed archive integrity testing and was extracted successfully.
- Source and configuration files were inspected.
- All XML resources parsed successfully; Arabic and French each contain all 376 base string keys.
- Android SDK is not installed in this execution environment.
- No Gradle executable or Gradle Wrapper JAR is available in the archive/runtime.
- A standalone Kotlin parser pass reported no syntax-style diagnostics in the changed files, but full compilation cannot be inferred from that pass because Android/Room/Coroutines dependencies are unavailable.
- Therefore Kotlin compilation, Room KSP processing, unit tests, APK assembly and device tests have not been run here.

## Release gate
1. Confirm the four permanent-signing GitHub secrets are present.
2. Run `Build APK` in GitHub Actions.
3. Confirm tests and both APK builds succeed.
4. Install the signed APK over the existing app on a test device using the original signing key.
5. Test login, year switching, sale/purchase cash flow, debt, returns, cancellation, backup/restore and archived-year read-only behavior using copied/test data.
6. Do not replace the production APK or use live store data until these checks pass.

## Known remaining risk
Staged split restore now verifies temporary year files before switching the master mappings atomically, but it has not yet been exercised by Gradle/device tests. It must be tested with a copied dataset, including forced interruption before and after the mapping switch. Old database files are intentionally retained after a successful restore and may use extra storage.
