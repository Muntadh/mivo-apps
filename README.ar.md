# تطبيقات Mivo

ثلاث تطبيقات، كلها تفتح نظام Mivo من https://mivoo.cloud، فأي تحديث للموقع يوصلها مباشرة بدون تحديث التطبيق.

| التطبيق | المجلد | يتبنى بـ |
|---|---|---|
| أندرويد (Google Play) | `android/` | Actions ← **Android app** |
| آيفون وآيباد (App Store) | `ios/` | Actions ← **iOS app** |
| ويندوز (ومعاه نسخة ماك) | `windows/` | Actions ← **Windows app** |

كل مرة يتغيّر شي بالمجلد، GitHub يبني التطبيق وحده. والملفات تنزّلها من صفحة الـ Run تحت **Artifacts**.

## أندرويد
1. **للتجربة:** نزّل `mivo-test.apk` من آخر Run ونصبه على الموبايل.
2. **لـ Google Play:** مرة وحدة بس: Actions ← Android app ← Run workflow ← أشّر «Make the upload key». نزّل الملف واحفظه بمكان أمين (فلاشة)، وحط السطرين الي بيه بـ Settings ← Secrets and variables ← Actions:
   - `MIVO_UPLOAD_KEY_B64`
   - `MIVO_UPLOAD_KEY_PASS`
3. شغّل Android app مرة ثانية، فيطلع `mivo-release.aab` موقّع. هذا الي ترفعه بـ Google Play Console.
4. حتى يفتح التطبيق بدون شريط المتصفح: بصفحة Google Play Console ← App integrity، انسخ بصمة SHA-256، وحطها بإعدادات السيرفر (`ANDROID_PACKAGE=com.mivoo.app` و `ANDROID_SHA256=...`).

## آيفون
1. كل مرة يتأكد إن التطبيق يتبنى بدون أخطاء.
2. للرفع لـ App Store (TestFlight) يحتاج حساب Apple Developer، وأربع قيم بـ Secrets: `APPLE_TEAM_ID`، `ASC_KEY_ID`، `ASC_ISSUER_ID`، `ASC_KEY_P8`. بعدها: Actions ← iOS app ← Run workflow ← أشّر «upload». ما تحتاج جهاز ماك.

## ويندوز
1. نزّل `Mivo.msi` من آخر Run ونصبه. ينفتح بنافذة خاصة بيه، بدون متصفح.
2. ويّاه نسخة ماك `Mivo.dmg`.

ملاحظة: أي مفتاح أو كلمة سر تنحط بـ GitHub Secrets بس، ولا تنكتب بالملفات.
