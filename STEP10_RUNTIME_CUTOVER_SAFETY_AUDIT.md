> Historical checkpoint document. For the current SmartStore 9.3 source state, see `README.md`, `BUILD_STATUS.md`, and `AUDIT_REPORT_AR.md`.

# SmartStore V6.0 — Step 10: Runtime cutover safety audit

## نتيجة هذه المرحلة

هذه حزمة تدقيق وخطة تنفيذ، وليست تنفيذًا لربط قواعد السنوات بعد. لم يتم تحويل مسارات التطبيق إلى قواعد البيانات المستقلة، ولم يتم تعديل قاعدة بيانات المستخدمين الفعلية.

## مقارنة المصدر

تمت مقارنة ملفات Kotlin الأساسية بين حزمة Step 8 وحزمة Step 9 audit:
- `MasterRepository.kt`
- `SplitDatabases.kt`
- `FinancialYearManager.kt`
- `StoreRepository.kt`
- `MainViewModel.kt`

محتوى هذه الملفات متطابق في الحزمتين. لذلك Step 9 لم يغيّر الربط التشغيلي؛ أضاف تقرير تدقيق فقط.

## نتائج الفحص البرمجي

1. `MainViewModel` لا يزال ينشئ/يستخدم `AppDatabase` القديمة.
2. `FinancialYearManager` ما زال ينفذ دورة حياة السنة المالية على قاعدة البيانات القديمة.
3. `StoreRepository` ما زال يقرأ ويكتب بيانات المتجر من قاعدة البيانات الموحدة القديمة.
4. `MasterRepository` موجود لكنه غير موصول بمسارات التشغيل الأساسية.
5. `YearDatabaseRegistry.open(..., requireWritable=true)` يفحص حالة إغلاق السنة عند فتح المقبض فقط. إرجاع `YearDataDatabase` وDAO خام يسمح بالاحتفاظ بالمقبض بعد إغلاق السنة، لذلك لا يحقق وحده منع الكتابة المستمر.
6. لا يوجد سجل عمليات دائم (operation journal) لتنسيق إنشاء السنة وإغلاقها وترحيل المخزون بين `master.db` وملف السنة.
7. `MasterDatabase` و`YearDataDatabase` يستخدمان `exportSchema = false` وإصدار schema يساوي 1؛ لا توجد سياسة ترحيل موثقة لتغييرات المخطط المستقبلية.
8. لا يمكن اعتبار معاملات Room في قاعدتين منفصلتين معاملة ذرية واحدة. يلزم منسق مراحل قابل لإعادة التشغيل، مع عمليات idempotent والتحقق بعد كل مرحلة.
9. يجب عدم حذف أو إعادة بناء ملفات `financial_year_<id>.db` بعد تفعيلها كبيانات حية. سلوك حذف ملفات الهدف عند إعادة محاولة `LegacySplitMigration` مقبول فقط قبل cutover، ويجب تعطيله بعده.
10. قاعدة `smartstore.db` يجب أن تبقى دون تعديل كمصدر رجوع حتى اكتمال التحقق من النسخ المنفصلة.

## التصميم المطلوب قبل التحويل

### A. جلسة سنة محكومة

لا تُرجع واجهة التشغيل `YearDataDatabase` أو DAO خامًا إلى ViewModel. أنشئ `YearDataSession` بواجهة محدودة، وتنفذ كل عملية كتابة داخل معاملة محلية بعد إعادة قراءة حالة السنة من `master.db`. يجب إبطال الجلسات أو رفض الكتابة إذا أصبحت السنة مغلقة.

### B. سجل عمليات دائم

يجب أن يحتوي سجل العملية على الأقل على:
- `operationId` ثابت.
- نوع العملية: إنشاء سنة / إغلاق سنة / ترحيل أرصدة.
- السنة المصدر والوجهة.
- الحالة والمرحلة الحالية.
- وقت الإنشاء وآخر تحديث.
- بيانات تحقق مختصرة أو بصمة للمدخلات.

لا تخزن أسرار كلمات المرور أو PIN في السجل. يجب أن تكون كل مرحلة قابلة لإعادة التنفيذ دون مضاعفة الأرصدة أو تكرار السجلات.

### C. تسلسل إنشاء سنة

1. إنشاء سجل عملية `PREPARED` في master.
2. إنشاء ملف سنة الوجهة دون جعله نشطًا.
3. نسخ البيانات المرجعية والأرصدة وفق قواعد العمل المحددة.
4. التحقق من الأعداد والعلاقات ومجاميع الأرصدة.
5. تسجيل اسم ملف السنة في master.
6. تفعيل السنة الجديدة في خطوة نهائية واحدة داخل master.
7. وضع العملية `COMPLETED`.

عند انقطاع التطبيق، تُستأنف العملية من آخر مرحلة مؤكدة. لا يُحذف ملف الوجهة تلقائيًا إذا كان قد أصبح نشطًا أو احتوى بيانات حية.

### D. تسلسل إغلاق سنة

1. قفل بدء عمليات كتابة جديدة للسنة.
2. انتظار/رفض الكتابات الجارية وفق سياسة واضحة.
3. التحقق من اكتمال ترحيل الأرصدة والقيود المطلوبة.
4. وضع السنة مغلقة في master.
5. تسجيل حدث التدقيق وإتمام العملية.
6. إعادة فحص حالة الإغلاق في كل محاولة كتابة لاحقة.

### E. التحويل التدريجي

- المرحلة الأولى: اختبار النسخ المنفصلة على نسخة بيانات تجريبية.
- المرحلة الثانية: تحويل تدفقات القراءة فقط ومقارنة النتائج بالقاعدة القديمة.
- المرحلة الثالثة: تحويل مسار كتابة واحد في كل مرة مع سجل تحقق.
- المرحلة الرابعة: تحويل دورة حياة السنة المالية.
- المرحلة الخامسة: تفعيل cutover بعد اجتياز اختبارات الاستعادة، العزل، الإغلاق، والانقطاع المفاجئ.
- الاحتفاظ بقاعدة `smartstore.db` وخيار الرجوع في الإصدار الأول الذي يستخدم الفصل الفعلي.

## اختبارات إلزامية قبل اعتبار الربط مكتملًا

- عدم ظهور أي سجل من سنة في سنة أخرى.
- منع الكتابة بعد إغلاق السنة، حتى باستخدام جلسة سبق فتحها.
- إعادة تشغيل التطبيق بعد انقطاعه في كل مرحلة من إنشاء سنة وإغلاقها.
- عدم تكرار رصيد المخزون أو حركات النقد عند استئناف العملية.
- مطابقة أعداد السجلات والعلاقات والمجاميع المالية بين المصدر والنسخة المنفصلة.
- استعادة نسخة احتياطية تشمل master وكل ملفات السنوات.
- ترقية مخطط Room من إصدار سابق دون فقدان البيانات.
- بناء Debug وRelease والتحقق من توقيع Release بالمفتاح الأصلي المحفوظ لدى المستخدم.

## ما لم يتم في هذه المرحلة

- لم تتم إضافة جدول operation journal إلى قاعدة البيانات؛ إضافة جدول دون سياسة migration واختبارات قد تكسر فتح `master.db`.
- لم يتم تعديل `MainViewModel` أو `StoreRepository` أو `FinancialYearManager` لأن التحويل الجزئي غير آمن.
- لم يتم بناء APK أو تشغيل اختبارات Android أو جهاز فعلي.
- لم يتم تعديل إعدادات التوقيع أو أسرار GitHub.

## حالة التسليم

Step 10 عبارة عن مراجعة أمان وخطة تنفيذ دقيقة مبنية على مقارنة ملفات المصدر. لا تعتبر نسخة تثبيت أو ميزة runtime مكتملة.


## Step 11 source checkpoint (2026-12-11)

Implemented in source (not yet build-verified):
- Added `YearDataSession`, a guarded facade that does not return a raw Room database.
- Guarded writes run inside a year-database Room transaction and re-read the master year closed flag before executing the callback.
- Added a per-year coroutine mutex shared by session reads/writes and the registry's `setClosed` operation. The close operation therefore serializes with guarded writes in this process.
- Replaced the registry's raw `open` / `openActive` entry points with `session` / `activeSession`.
- Removed automatic deletion of an existing year database during migration retry. A pre-existing target now stops migration for inspection rather than risking deletion.

Important limits:
- Existing `MainViewModel`, `StoreRepository`, and `FinancialYearManager` call sites still use `AppDatabase`; they are not switched to the split databases.
- All year-close operations must be routed through `YearDatabaseRegistry.setClosed` before the mutex can protect every close/write race. Existing legacy close paths have not yet been migrated.
- A process crash between separate master/year database operations is not a cross-database atomic transaction. A durable operation journal and recovery state machine remain required.
- No Room schema was changed in this checkpoint. No Android build, instrumentation test, or device test was run.
