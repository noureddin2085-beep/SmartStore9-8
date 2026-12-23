# تقرير التحديث الأمني الشامل — SmartStore 9.6.0

- **الإصدار:** `9.6.0` (`versionCode = 90600`)
- **المرجع السابق:** `SmartStore-v9.5.2.zip` (`versionCode = 90502`)
- **معرّف التطبيق:** `com.smartstore.app` (ثابت للحفاظ على إمكانية التحديث فوق النسخ السابقة)
- **إعدادات التوقيع:** لم تُغيَّر أسماء أسرار التوقيع أو إعدادات `signingConfigs`.

## ملخص الإصلاحات الأمنية المطبّقة

### 1. تفعيل التعتيم والحماية في R8 / ProGuard (`app/proguard-rules.pro`)
- استُبدلت قاعدة `-keep class com.smartstore.app.** { *; }` بقواعد محددة فقط لكيانات Room وDAOs و`RoomDatabase` و`UserRole` و`Permission` و`WorkManager` workers.
- يتيح هذا تفعيل تقليص الكود وتعتيمه في نسخ `release` مع الحفاظ على عمل الانعكاس (Reflection) للأنظمة اللازمة.

### 2. الحظر التدريجي والتحقق من الصلاحيات في `MainViewModel.kt`
- توحيد منطق الحظر (`remainingLockoutSeconds` / `recordAuthFailure` / `resetAuthFailure`) وتطبيقه على `login()` و`verifyUserPin()` (في نافذة تبديل الحسابات) و`openFinancialYear()` و`unlockPasswordManager()` و`wipe()`.
- إضافة حراس صلاحيات داخل طبقة المنطق (`requireAdmin` / `requirePermission`) لعمليات إدارة المستخدمين والنسخ الاحتياطي والاستعادة ومسح البيانات وإدارة كلمات مرور السنوات المالية.
- فرض حد أقصى لحجم ملفات النسخ الاحتياطي المستوردة (`25 MB`) لمنع استهلاك الذاكرة (OOM/DoS).
- رفع الحد الأدنى لطول كلمة سر النسخة الاحتياطية المحمولة إلى `10` أحرف (`BackupCrypto.MIN_PASSPHRASE_LENGTH`).

### 3. تقوية التشفير وتأمين بيانات الاعتماد
- **`PinSecurity.kt`:** التحقق من طول `salt` (`16` بايت) وطول الـ hash (`32` بايت)، وتصفير مصفوفة `char[]` في `finally`، وإضافة `verifyHashedOnly()`.
- **`FinancialYearSecurity.kt`:** نقل `spec.clearPassword()` وتصفير `char[]` إلى داخل `finally`، وإضافة `needsRehash()` لتمييز تجزئات `pbkdf2-sha1` القديمة وترقيتها.
- **`BackupCrypto.kt`:** إضافة تنسيقي `SSBK3` (محلي) و`SSBK4` (محمول) مع توثيق الترويسة (`GCM AAD`) مع إبقاء القدرة الكاملة على فك تشفير النسخ القديمة `SSBK1` و`SSBK2`.
- **`AdminSync.kt`:** منع التخزين الصريح (fail-closed) إذا فشل تشفير `AndroidKeyStore`، ونقل رمز الوصول إلى ترويسة `Authorization: Bearer` بدل جسم JSON، وتعطيل إعادة التوجيه التلقائي (`instanceFollowRedirects = false`)، والترقية التلقائية للرموز القديمة غير المشفرة عند قراءتها.

### 4. تحصين نظام الترخيص (`LicenseManager.kt`)
- تشفير رمز الترخيص المخزّن محلياً عبر `BackupCrypto` (`AndroidKeyStore`) مع ترحيل تلقائي للرموز القديمة.
- التحقق من حقل انتهاء الصلاحية `exp` داخل التوقيع إن وُجد.
- إضافة آلية `last_seen_ms` لمقاومة إرجاع ساعة الجهاز وتمديد الفترة التجريبية.
- تعطيل إعادة التوجيه التلقائي وتغيير `User-Agent` إلى `SmartStore/9.6.0 (Android)`.
- قصر `clearActivationForTest()` على النسخ القابلة للتصحيح (`FLAG_DEBUGGABLE`) فقط.

### 5. النسخ الاحتياطي وتصدير الملفات والطباعة
- **`AutoBackup.kt`:** حفظ النسخ التلقائية في المجلد الداخلي الخاص `filesDir/backups` (مع قراءة توافقية لأي نسخة قديمة في التخزين الخارجي)، ورفض الملفات غير المشفرة في `AutoBackup.read()`.
- **`BackupCodec.kt`:** رفض استعادة مستخدم بدون رمز `pin` صالح بدل التعيين الصامت لقيمة افتراضية (`"123456"`).
- **`ProfitExport.kt` و`ExcelExporter.kt`:** تحييد محاولات حقن صيغ الجداول (Formula Injection: `=`, `+`, `-`, `@`, `\t`, `\r`)، ونقل ملفات CSV المؤقتة إلى التخزين الداخلي `filesDir/exports` مع حذف الملفات الأقدم من 24 ساعة.
- **`file_paths.xml`:** إضافة مسارات داخلية لـ `exports/` و`prints/`.
- **`InvoicePrinter.kt`:** تعطيل `javaScriptEnabled` و`allowFileAccess` و`allowContentAccess` صراحةً، وتهريب `"` و`'` في `esc()`، واستخدام `WeakReference<WebView>`.

### 6. تحصين الخادم ولوحة الإدارة وGitHub Actions
- **`admin-dashboard/admin-api.php` و`sample-api.php`:**
  - جعل `enforce_rate_limit` يعمل بنمط fail-closed في مجلد خاص (`SMARTSTORE_RATE_LIMIT_DIR` أو مجلد فرعي بصلاحية `0700`).
  - كتابة ملف قاعدة بيانات التراخيص ذرياً (`tempnam` + `chmod 0600` + `rename`) مع قفل ملف مستقل `.lock`.
  - إضافة ترويسات `Strict-Transport-Security` و`Cache-Control: no-store`.
  - دعم `SMARTSTORE_ALLOWED_ORIGIN` لمطابقة أصل CORS بدقة (بدون `*`).
  - دعم `SMARTSTORE_TRUST_PROXY=1` خلف Reverse Proxy موثوق.
  - ترقية مفاتيح التراخيص الجديدة إلى 64 بت (`XXXX-XXXX-XXXX-XXXX`) مع سجل تدقيق `SMARTSTORE_ADMIN_AUDIT_LOG` في `admin-api.php`.
  - إضافة `ver: 2` و`keyHash` و`exp` (افتراضياً 365 يوماً عبر `SMARTSTORE_TOKEN_TTL_DAYS`) في رمز `sample-api.php`، مع التحقق من صيغة البريد الإلكتروني.
- **`admin-dashboard/index.html`:** إضافة وسم `Content-Security-Policy` صارم.
- **`.github/workflows/build-apk.yml`:** تمرير `github.ref_name` عبر `env:` لمنع حقن الأوامر في Shell، وضبط صلاحيات ملفات التوقيع (`chmod 600` / `umask 077`)، وإضافة خطوة تنظيف `if: always()` لحذف `smartstore-release.keystore` و`keystore.properties`، وفصل artifact نسخة `debug` الداخلية (احتفاظ 3 أيام فقط).

## ملاحظات مهمة قبل النشر
1. **تحديث الخادم (مهم للمزامنة):** لأن `AdminSync.kt` يرسل الرمز الآن في ترويسة `Authorization: Bearer <token>` بدلاً من جسم JSON، تأكد من تحديث نقطة استقبال المزامنة على خادمك لقراءة هذه الترويسة.
2. **كلمات المرور الافتراضية للحسابات:** لا يزال التطبيق ينشئ الحسابات الافتراضية في `AppDatabase.kt` و`StoreRepository.kt` للحفاظ على توافق الاختبارات والتهيئة الحالية؛ يُنصح بتغيير رموز `PIN` الافتراضية فور التثبيت وإضافة معالج تهيئة إلزامي في تحديث لاحق.
3. **حدود التحقق في هذه البيئة:** لم يتوفر Android SDK أو Gradle هنا لتجميع Kotlin أو تشغيل اختبارات الوحدة وبناء APK؛ يجب تشغيل `Build APK` في GitHub Actions واختبار التثبيت والترقية والاستعادة على جهاز اختباري ببيانات منسوخة قبل الاعتماد الإنتاجي.
