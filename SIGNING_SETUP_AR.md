# إعداد مفتاح توقيع SmartStore الدائم

## مهم
- احتفظ بملف `smartstore-release.keystore` في مكان آمن خارج مستودع GitHub.
- لا ترفع ملف المفتاح أو `keystore.properties` إلى المستودع.
- لا تفقد المفتاح أو كلمات المرور؛ لا يمكن إصدار تحديث متوافق من دونها.
- جميع نسخ Debug وRelease أصبحت تتطلب هذا المفتاح، ولن ترجع تلقائياً إلى مفتاح Android Debug المؤقت.

## أسرار GitHub المطلوبة
من المستودع: Settings > Secrets and variables > Actions > New repository secret

أنشئ الأسرار الأربعة التالية بالقيم الموجودة في ملف `SmartStore-signing-credentials.txt`:
1. `SMARTSTORE_KEYSTORE_BASE64`: محتوى الملف `smartstore-keystore-base64.txt` كاملاً.
2. `SMARTSTORE_STORE_PASSWORD`: قيمة `storePassword`.
3. `SMARTSTORE_KEY_ALIAS`: قيمة `keyAlias`.
4. `SMARTSTORE_KEY_PASSWORD`: قيمة `keyPassword`.

بعد حفظ الأسرار، شغّل workflow باسم Build APK من تبويب Actions. سيُبنى Debug وRelease بالتوقيع نفسه.

## البناء المحلي
ضع ملف المفتاح في `app/smartstore-release.keystore` وأنشئ `keystore.properties` في جذر المشروع، بالشكل التالي:
```properties
storeFile=app/smartstore-release.keystore
storePassword=ضع_كلمة_مرور_المخزن
keyAlias=smartstore-upload
keyPassword=ضع_كلمة_مرور_المفتاح
```
لا ترفع `keystore.properties` إلى GitHub.
