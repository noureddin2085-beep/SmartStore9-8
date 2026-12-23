# Backup and restore status — SmartStore 9.3 source audit

## Backup
- `SplitStoreRepository.snapshot()` reads master metadata and data from every registered financial-year database.
- Backup includes products, sales, purchases, expenses, categories, suppliers, customers, cash entries, users, financial years, app settings and administrative audit records.
- User PINs are normalized to salted hashes in the backup JSON.
- Financial-year password hashes and the master-password hash are included as hashes, not plaintext passwords. Treat backup files as confidential.
- Local automatic backups use AES-GCM with a device-bound Android Keystore key.
- Portable backups use AES-GCM with a key derived from a user passphrase.

## Restore
- The legacy single-database restore validates year membership and product/customer references and uses one Room transaction.
- Split-database restore validates the active year and some year references, then writes master metadata and each year file in separate transactions.
- Split restore is not yet crash-resumable or atomic across all databases. A process interruption can leave a partially restored dataset.
- The split restore path needs complete relationship validation, explicit replacement semantics for users/years/audit metadata, a durable staging journal and interruption/retry tests before production use.

## Release requirement
Do not test restore against the only copy of real business data. Use a duplicate dataset and verify every year, invoice, debt, cash entry and user credential after restoration.
