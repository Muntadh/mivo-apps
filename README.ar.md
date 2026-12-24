# تطبيقات Mivo

ثلاث تطبيقات، كلها تفتح نظام Mivo من https://mivoo.cloud، فأي تحديث للموقع يوصلها مباشرة بدون تحديث التطبيق.

| التطبيق | المجلد | يتبنى بـ |
|---|---|---|
| أندرويد (Google Play) | `android/` | Actions ← **Android app** |
| آيفون وآيباد (App Store) | `ios/` | Actions ← **iOS app** |
| ويندوز (ومعاه نسخة ماك) | `windows/` | Actions ← **Windows app** |

كل مرة يتغيّر شي بالمجلد، GitHub يبني التطبيق وحده. والملفات تنزّلها من صفحة الـ Run تحت **Artifacts**.

## أندرويد
تطبيق بنافذة خاصة بيه: كاميرا تقرا الباركود، طباعة الوصل مباشرة على طابعة 80 أو 58 ملم (شبكة أو بلوتوث)، PDF، حفظ الملفات، وقفل بالبصمة. كل رفعة تنبني وتنجرب على تلفون افتراضي بمحل وهمي.

1. **للتجربة:** نزّل `mivo-try.apk` من آخر Run ونصبه على الموبايل.
2. **مفتاح الرفع، مرة وحدة بس:** نزّل `android/make-upload-key.cmd` على حاسبتك وافتحه بضغطتين. يسوي المفتاح بمجلد «Mivo Google Play key» بالمستندات، ويفتحلك صفحة GitHub حتى تلصق قيمتين: `MIVO_UPLOAD_KEY_B64` و `MIVO_UPLOAD_KEY_PASS`. احفظ نسخة من المجلد بفلاشة. إذا ضاع، گوگل تبدله من Play Console.
3. شغّل Android app مرة ثانية، فيطلع `mivo-release.aab` موقّع. هذا اللي ينرفع بـ Google Play Console.
4. **التنبيهات:** من مشروع Firebase بيه تطبيق أندرويد باسم `com.mivoo.app`، انسخ كل ملف `google-services.json` والصقه بـ Secret اسمه `MIVO_GOOGLE_SERVICES`. بدونه التطبيق ينبني عادي، بس بلا تنبيهات.
5. حتى يشتغل حضور الموظفين بالبصمة من داخل التطبيق: انسخ بصمة SHA-256 من Play Console ← App integrity، وحطها بإعدادات السيرفر (`ANDROID_PACKAGE=com.mivoo.app` و `ANDROID_SHA256=...`).

المستودع عام، فالمفتاح ما يصير يطلع بملفات البناء ولا بالكود.

## آيفون
1. كل مرة يتأكد إن التطبيق يتبنى بدون أخطاء.
2. للرفع لـ App Store (TestFlight) يحتاج حساب Apple Developer، وأربع قيم بـ Secrets: `APPLE_TEAM_ID`، `ASC_KEY_ID`، `ASC_ISSUER_ID`، `ASC_KEY_P8`. بعدها: Actions ← iOS app ← Run workflow ← أشّر «upload». ما تحتاج جهاز ماك.

## ويندوز
1. نزّل `Mivo.msi` من آخر Run ونصبه. ينفتح بنافذة خاصة بيه، بدون متصفح.
2. ويّاه نسخة ماك `Mivo.dmg`.

ملاحظة: أي مفتاح أو كلمة سر تنحط بـ GitHub Secrets بس، ولا تنكتب بالملفات.
