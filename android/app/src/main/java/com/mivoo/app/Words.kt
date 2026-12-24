package com.mivoo.app

import android.content.Context
import android.content.SharedPreferences
import java.util.Locale

/** The few words the phone itself shows, in the language the person chose inside Mivo (kept after each start). */
object Words {
    private lateinit var kept: SharedPreferences
    fun start(c: Context) { kept = c.getSharedPreferences("mivo", Context.MODE_PRIVATE) }

    var lang: String
        get() = kept.getString("lang", null) ?: when (Locale.getDefault().language) { "en" -> "en"; "ckb", "ku" -> "ku"; else -> "ar" }
        set(v) { if (v in listOf("ar", "en", "ku") && v != kept.getString("lang", null)) kept.edit().putString("lang", v).apply() }
    val rightToLeft get() = lang != "en"

    private val all = mapOf(
        "off.title" to listOf("ما كو اتصال بالإنترنت", "No internet connection", "پەیوەندی ئینتەرنێت نییە"),
        "off.body" to listOf("من يرجع النت يفتح ميفو وحده.", "Mivo opens by itself when you are back online.", "کە ئینتەرنێت گەڕایەوە میڤۆ خۆی دەکرێتەوە."),
        "off.server" to listOf("ما وصلنا لميفو هسه", "Mivo can’t be reached right now", "ئێستا ناگەینە میڤۆ"),
        "off.serverBody" to listOf("النت شغال، بس الخادم ما جاوب. حاول بعد شوية.", "You are online, but the server did not answer. Try again in a moment.", "ئینتەرنێت هەیە، بەڵام سێرڤەر وەڵامی نەدایەوە. کەمێکی تر هەوڵ بدەوە."),
        "off.retry" to listOf("حاول مرة ثانية", "Try again", "دووبارە هەوڵ بدەوە"),
        "old.title" to listOf("متصفح التلفون قديم", "This phone’s web view is too old", "وێبڤیوی مۆبایلەکە کۆنە"),
        "old.body" to listOf("حدّث «Android System WebView» من Google Play، وبعدها افتح ميفو.", "Update “Android System WebView” from Google Play, then open Mivo again.", "«Android System WebView» لە Google Play نوێ بکەرەوە، پاشان میڤۆ بکەرەوە."),
        "old.go" to listOf("حدّثه", "Update it", "نوێی بکەرەوە"),
        "ok" to listOf("تمام", "OK", "باشە"),
        "cancel" to listOf("إلغاء", "Cancel", "هەڵوەشاندنەوە"),
        "done" to listOf("تم", "Done", "تەواو"),
        "settings" to listOf("افتح الإعدادات", "Open Settings", "ڕێکخستنەکان بکەرەوە"),
        "scan.hint" to listOf("خلي الباركود داخل الإطار", "Hold the barcode inside the frame", "بارکۆدەکە لە ناو چوارچێوەکەدا دابنێ"),
        "scan.light" to listOf("الضوء", "Light", "ڕووناکی"),
        "scan.none" to listOf("ما كو كاميرا بهذا الجهاز.", "This device has no camera.", "ئەم ئامێرە کامێرای نییە."),
        "scan.denied" to listOf("الكاميرا مطفّأة لميفو. شغّلها من إعدادات التلفون.", "The camera is off for Mivo. Turn it on in the phone’s Settings.", "کامێرا بۆ میڤۆ کوژاوەتەوە. لە ڕێکخستنەکانی مۆبایل هەڵیبکە."),
        "print" to listOf("طباعة", "Print", "چاپکردن"),
        "print.other" to listOf("طابعة ثانية", "Another printer", "چاپکەرێکی تر"),
        "pdf" to listOf("إرسال PDF", "Send as PDF", "ناردن وەک PDF"),
        "file.open" to listOf("فتح", "Open", "کردنەوە"),
        "file.share" to listOf("إرسال", "Send", "ناردن"),
        "file.save" to listOf("حفظ بالتلفون", "Save to the phone", "پاشەکەوتکردن لە مۆبایل"),
        "file.saved" to listOf("انحفظ الملف.", "The file is saved.", "فایلەکە پاشەکەوت کرا."),
        "file.bad" to listOf("ما گدرنا نجيب الملف. حاول مرة ثانية.", "The file could not be fetched. Try again.", "نەتوانرا فایلەکە بهێنرێت. دووبارە هەوڵ بدەوە."),
        "file.none" to listOf("ما كو تطبيق يفتح هذا الملف. أرسله أو احفظه.", "No app on this phone opens this file. Send it or save it.", "هیچ ئەپێک ئەم فایلە ناکاتەوە. بینێرە یان پاشەکەوتی بکە."),
        "rp.printer" to listOf("طابعة الوصل", "Receipt printer", "چاپکەری پسوڵە"),
        "rp.set" to listOf("اربط طابعة الوصل", "Connect a receipt printer", "چاپکەری پسوڵە ببەستەوە"),
        "rp.change" to listOf("إعدادات طابعة الوصل", "Receipt printer settings", "ڕێکخستنی چاپکەری پسوڵە"),
        "rp.intro" to listOf("الوصل يروح مباشرة لطابعة 80 أو 58 ملم، بدون برنامج ثاني.", "Receipts go straight to an 80 or 58 mm printer, with no other app.", "پسوڵەکان ڕاستەوخۆ دەچنە چاپکەری ٨٠ یان ٥٨ ملم، بێ ئەپێکی تر."),
        "rp.net" to listOf("شبكة أو واي فاي", "Network or Wi‑Fi", "تۆڕ یان وای‌فای"),
        "rp.bt" to listOf("بلوتوث", "Bluetooth", "بلوتوس"),
        "rp.ip" to listOf("عنوان الطابعة", "Printer address", "ناونیشانی چاپکەر"),
        "rp.ipHint" to listOf("مكتوب بورقة الفحص، مثل 192.168.1.100", "It is on the printer’s self-test page, such as 192.168.1.100", "لە پەڕەی تاقیکردنەوەی چاپکەرەکەدایە، وەک 192.168.1.100"),
        "rp.find" to listOf("دوّر عليها بالشبكة", "Find it on the network", "لە تۆڕدا بیدۆزەرەوە"),
        "rp.finding" to listOf("دا أدوّر…", "Looking…", "دەگەڕێم…"),
        "rp.notFound" to listOf("ما لگينا طابعة. تأكد إنها شغالة وعلى نفس الواي فاي.", "No printer was found. Check that it is on and on the same Wi‑Fi.", "هیچ چاپکەرێک نەدۆزرایەوە. دڵنیابە کارایە و لەسەر هەمان وای‌فایە."),
        "rp.pair" to listOf("اقترن بالطابعة من إعدادات البلوتوث أول، وبعدها تطلع هنا.", "Pair the printer in Bluetooth settings first, then it appears here.", "سەرەتا چاپکەرەکە لە ڕێکخستنەکانی بلوتوس جووت بکە، پاشان لێرە دەردەکەوێت."),
        "rp.pairGo" to listOf("إعدادات البلوتوث", "Bluetooth settings", "ڕێکخستنەکانی بلوتوس"),
        "rp.btAsk" to listOf("اسمح لميفو يوصل للطابعة", "Let Mivo reach the printer", "ڕێگە بدە میڤۆ بگاتە چاپکەرەکە"),
        "rp.direct" to listOf("اطبع الوصل مباشرة بدون سؤال", "Print receipts at once, without asking", "پسوڵەکان یەکسەر چاپ بکە، بێ پرسیار"),
        "rp.test" to listOf("اطبع تجربة", "Print a test", "تاقیکردنەوەیەک چاپ بکە"),
        "rp.save" to listOf("حفظ", "Save", "پاشەکەوتکردن"),
        "rp.pick" to listOf("اكتب عنوان الطابعة أو اخترها أول.", "Type the printer’s address or choose it first.", "سەرەتا ناونیشانی چاپکەرەکە بنووسە یان هەڵیبژێرە."),
        "rp.sending" to listOf("دا نطبع…", "Printing…", "چاپ دەکرێت…"),
        "rp.sent" to listOf("راح الوصل للطابعة.", "The receipt went to the printer.", "پسوڵەکە چوو بۆ چاپکەر."),
        "rp.fail" to listOf("ما وصلنا للطابعة. تأكد إنها شغالة وبيها ورق، وعلى نفس الشبكة أو قريبة.", "The printer could not be reached. Check that it is on, has paper, and is on the same network or nearby.", "نەگەیشتینە چاپکەر. دڵنیابە کارایە و کاغەزی تێدایە، و لەسەر هەمان تۆڕە یان نزیکە."),
        "rp.testLine" to listOf("الطابعة مربوطة بميفو", "The printer is connected to Mivo", "چاپکەرەکە بە میڤۆوە بەستراوە"),
        "lock.why" to listOf("افتح ميفو", "Unlock Mivo", "میڤۆ بکەرەوە"),
        "lock.title" to listOf("ميفو مقفول", "Mivo is locked", "میڤۆ داخراوە"),
        // the kinds of alerts, as the phone's settings list them. KU-REVIEW
        "al.order" to listOf("طلبات المتجر", "Store orders", "داواکارییەکانی فرۆشگا"),
        "al.low" to listOf("مواد قربت تخلص", "Items running low", "کاڵای نزیک لە تەواوبوون"),
        "al.due" to listOf("ديون صار موعدها", "Debts due", "قەرزی کاتی هاتووە"),
        "al.night" to listOf("ملخص الليلة", "Tonight’s summary", "پوختەی ئەمشەو"),
        "al.guard" to listOf("حارس المالك", "Owner’s guard", "پاسەوانی خاوەن"),
        "al.line" to listOf("الطابور", "The queue", "ڕیز"),
        "leave.none" to listOf("ما كو تطبيق يفتح هذا الرابط.", "No app on this phone opens this link.", "هیچ ئەپێک ئەم بەستەرە ناکاتەوە."),
    )

    fun t(key: String): String = all[key]?.get(when (lang) { "en" -> 1; "ku" -> 2; else -> 0 }) ?: key
}
