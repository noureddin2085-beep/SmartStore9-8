# SmartStore 9.8.0 — Import Center complete + UI polish

## Import
- Products (ProductImportEngine)
- Customers & Suppliers (ContactImportEngine)
- Wizard: pick → map → preview → commit
- Duplicate policy: update / skip
- Batch transactional writes (no auto cash for product stock set)
- Row capacity raised to **5000** per sheet (chunk ceiling for this phase)

## UI
- Import Center: entity chips, step indicator, semantic cards
- Dashboard: StatMiniCard uses subtleSurface + cardBorder

## Version
- 90800 / 9.8.0
