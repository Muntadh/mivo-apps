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
التطبيق يفتح على شاشة الدخول ويعرض شغل الشركة بس، بدون أسعار ولا اشتراك (شرط أبل). بيه: مسح الباركود بالكاميرا، الطباعة وإرسال PDF، قفل الوجه، اختصارات على الأيقونة، وشاشة لانقطاع النت.
1. كل تغيير بـ `ios/` ينبني بـ Xcode 26، ويتجرب على آيفون وآيباد افتراضي ويا محل وهمي (`ios/test/`). الصور تلگاها بصفحة الـ Run تحت **Artifacts**.
2. للرفع إلى TestFlight يحتاج اشتراك Apple Developer Program، وقيمتين بـ Settings ← Secrets and variables ← Actions: `ASC_ISSUER_ID` و`ASC_KEY_P8`، ورقم المفتاح (KID) مكتوب بأول `ios.yml`. بعدها: Actions ← iOS app ← Run workflow ← أشّر «upload». ما تحتاج جهاز ماك.
3. حتى يشتغل حضور الموظفين ببصمة الوجه جوه التطبيق: `APPLE_TEAM_ID` موجود بإعدادات Vercel لموقع Mivo.

## ويندوز
1. نزّل `Mivo.msi` من آخر Run ونصبه. ينفتح بنافذة خاصة بيه، بدون متصفح.
2. ويّاه نسخة ماك `Mivo.dmg`.

ملاحظة: أي مفتاح أو كلمة سر تنحط بـ GitHub Secrets بس، ولا تنكتب بالملفات.
