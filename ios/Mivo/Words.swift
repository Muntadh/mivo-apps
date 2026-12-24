import Foundation

/// The few words the phone itself shows, in the language the person chose inside Mivo (kept after each start).
enum Words {
    static var lang: String {
        get { UserDefaults.standard.string(forKey: "lang") ?? (Locale.preferredLanguages.first?.hasPrefix("en") == true ? "en" : "ar") }
        set { if ["ar", "en", "ku"].contains(newValue) { UserDefaults.standard.set(newValue, forKey: "lang") } }
    }
    static var rightToLeft: Bool { lang != "en" }

    private static let all: [String: [String]] = [
        "off.title": ["ما كو اتصال بالإنترنت", "No internet connection", "پەیوەندی ئینتەرنێت نییە"],
        "off.body": ["من يرجع النت يفتح ميفو وحده.", "Mivo opens by itself when you are back online.", "کە ئینتەرنێت گەڕایەوە میڤۆ خۆی دەکرێتەوە."],
        "off.server": ["ما وصلنا لميفو هسه", "Mivo can’t be reached right now", "ئێستا ناگەینە میڤۆ"],
        "off.serverBody": ["النت شغال، بس الخادم ما جاوب. حاول بعد شوية.", "You are online, but the server did not answer. Try again in a moment.", "ئینتەرنێت هەیە، بەڵام سێرڤەر وەڵامی نەدایەوە. کەمێکی تر هەوڵ بدەوە."],
        "off.retry": ["حاول مرة ثانية", "Try again", "دووبارە هەوڵ بدەوە"],
        "ok": ["تمام", "OK", "باشە"], "cancel": ["إلغاء", "Cancel", "هەڵوەشاندنەوە"], "done": ["تم", "Done", "تەواو"],
        "scan.hint": ["خلي الباركود داخل الإطار", "Hold the barcode inside the frame", "بارکۆدەکە لە ناو چوارچێوەکەدا دابنێ"],
        "scan.light": ["الضوء", "Light", "ڕووناکی"],
        "scan.none": ["ما كو كاميرا بهذا الجهاز.", "This device has no camera.", "ئەم ئامێرە کامێرای نییە."],
        "scan.denied": ["الكاميرا مطفّأة لميفو. شغّلها من إعدادات الآيفون.", "The camera is off for Mivo. Turn it on in the iPhone’s Settings.", "کامێرا بۆ میڤۆ کوژاوەتەوە. لە ڕێکخستنەکانی ئایفۆن هەڵیبکە."],
        "settings": ["افتح الإعدادات", "Open Settings", "ڕێکخستنەکان بکەرەوە"],
        "print": ["طباعة", "Print", "چاپکردن"], "pdf": ["إرسال أو حفظ PDF", "Send or save as PDF", "ناردن یان پاشەکەوتکردن وەک PDF"],
        "lock.why": ["افتح ميفو", "Unlock Mivo", "میڤۆ بکەرەوە"],
        "lock.title": ["ميفو مقفول", "Mivo is locked", "میڤۆ داخراوە"],
    ]

    static func t(_ key: String) -> String {
        guard let w = all[key] else { return key }
        return w[lang == "en" ? 1 : lang == "ku" ? 2 : 0]
    }
}
