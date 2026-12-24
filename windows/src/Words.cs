using System.Collections.Generic;
using System.Globalization;

namespace Mivo
{
    /// The few words the app itself shows, in the language the person chose inside Mivo.
    static class Words
    {
        public static string Lang
        {
            get => Kept.Now.lang ?? (CultureInfo.CurrentUICulture.TwoLetterISOLanguageName == "en" ? "en" : CultureInfo.CurrentUICulture.TwoLetterISOLanguageName == "ku" ? "ku" : "ar");
            set { if ((value == "ar" || value == "en" || value == "ku") && value != Kept.Now.lang) { Kept.Now.lang = value; Kept.Save(); } }
        }
        public static bool Rtl => Lang != "en";

        // Kurdish waits for a native speaker's review, like the rest of Mivo
        public static readonly Dictionary<string, string[]> All = new Dictionary<string, string[]> {
            ["wv"] = new[] { "ميفو يحتاج جزء من مايكروسوفت اسمه WebView2، وما موجود على هاي الحاسبة.\n\nاضغط OK حتى تنفتح صفحته بمايكروسوفت، نصّبه وبعدها افتح ميفو.", "Mivo needs a part from Microsoft called WebView2, and this computer does not have it.\n\nPress OK to open its page at Microsoft, install it, then open Mivo.", "میڤۆ پێویستی بە بەشێکی مایکرۆسۆفتە بە ناوی WebView2 و لەم کۆمپیوتەرەدا نییە.\n\nOK دابگرە بۆ کردنەوەی پەڕەکەی، دایمەزرێنە و پاشان میڤۆ بکەرەوە." },
            ["off.title"] = new[] { "ماكو اتصال بالإنترنت", "No internet connection", "پەیوەندی ئینتەرنێت نییە" },
            ["off.body"] = new[] { "من يرجع النت يفتح ميفو وحده.", "Mivo opens by itself when you are back online.", "کە ئینتەرنێت گەڕایەوە میڤۆ خۆی دەکرێتەوە." },
            ["off.server"] = new[] { "ما وصلنا لميفو هسه", "Mivo can’t be reached right now", "ئێستا ناگەینە میڤۆ" },
            ["off.serverBody"] = new[] { "النت شغال، بس الخادم ما جاوب. نحاول وحدنا كل شوية.", "You are online, but the server did not answer. We keep trying by ourselves.", "ئینتەرنێت هەیە، بەڵام سێرڤەر وەڵامی نەدایەوە. خۆمان هەوڵ دەدەینەوە." },
            ["off.retry"] = new[] { "حاول هسه", "Try now", "ئێستا هەوڵ بدەوە" },
            ["p.receipt"] = new[] { "اطبع الوصل", "Print the receipt", "پسوڵەکە چاپ بکە" },
            ["p.label"] = new[] { "اطبع الملصق", "Print the label", "لەیبڵەکە چاپ بکە" },
            ["p.page"] = new[] { "اطبع الورقة", "Print the page", "پەڕەکە چاپ بکە" },
            ["p.set"] = new[] { "الطابعات", "Printers", "چاپکەرەکان" },
            ["p.setBody"] = new[] { "اختار طابعة لكل نوع ورق على هاي الحاسبة.", "Choose a printer for each kind of paper on this computer.", "بۆ هەر جۆرە کاغەزێک چاپکەرێک هەڵبژێرە لەم کۆمپیوتەرەدا." },
            ["k.receipt"] = new[] { "الوصل", "Receipts", "پسوڵە" }, ["k.label"] = new[] { "ملصقات الباركود", "Barcode labels", "لەیبڵی بارکۆد" }, ["k.page"] = new[] { "فواتير وتقارير A4", "A4 invoices and reports", "پسوڵە و ڕاپۆرتی A4" },
            ["p.which"] = new[] { "الطابعة", "Printer", "چاپکەر" },
            ["p.none"] = new[] { "ماكو طابعة منصّبة على هاي الحاسبة. نصّبها من إعدادات ويندوز، أو احفظ الورقة PDF.", "No printer is installed on this computer. Add one in Windows Settings, or save the paper as PDF.", "هیچ چاپکەرێک لەم کۆمپیوتەرەدا دانەمەزراوە. لە ڕێکخستنەکانی ویندۆزەوە زیادی بکە، یان وەک PDF پاشەکەوتی بکە." },
            ["p.direct"] = new[] { "بعد هاي المرة اطبع مباشرة بدون سؤال", "From now on print at once, without asking", "لەمەودوا ڕاستەوخۆ چاپ بکە، بەبێ پرسیار" },
            ["p.directHint"] = new[] { "تگدر تبدل الطابعة بأي وقت من قائمة حسابك.", "You can change the printer any time from your account menu.", "هەر کاتێک دەتوانیت چاپکەرەکە لە لیستی هەژمارەکەتەوە بگۆڕیت." },
            ["p.ask"] = new[] { "اسأل كل مرة", "Ask every time", "هەموو جارێک بپرسە" },
            ["p.copies"] = new[] { "عدد النسخ", "Copies", "ژمارەی کۆپی" },
            ["p.go"] = new[] { "اطبع", "Print", "چاپ بکە" }, ["p.pdf"] = new[] { "احفظ PDF", "Save as PDF", "پاشەکەوتی PDF" }, ["p.cancel"] = new[] { "إلغاء", "Cancel", "هەڵوەشاندنەوە" }, ["p.done"] = new[] { "تم", "Done", "تەواو" },
            ["p.props"] = new[] { "إعدادات الطابعة بويندوز", "Printer settings in Windows", "ڕێکخستنی چاپکەر لە ویندۆز" },
            ["s.ready"] = new[] { "جاهزة", "Ready", "ئامادەیە" }, ["s.off"] = new[] { "ما متصلة", "Not connected", "پەیوەست نییە" }, ["s.paper"] = new[] { "خلص ورقها", "Out of paper", "کاغەزی تەواو بووە" }, ["s.trouble"] = new[] { "بيها مشكلة", "Has a problem", "کێشەی هەیە" },
            ["t.sent"] = new[] { "انرسل إلى %p", "Sent to %p", "نێردرا بۆ %p" }, ["t.change"] = new[] { "بدّل", "Change", "بگۆڕە" },
            ["t.stuck"] = new[] { "%p ما طبعت بعد. تأكد إنها مشتغلة وبيها ورق.", "%p has not printed yet. Check that it is on and has paper.", "%p هێشتا چاپی نەکردووە. دڵنیا بە کە کارایە و کاغەزی تێدایە." },
            ["t.fail"] = new[] { "ما گدرنا نطبع على %p. جرّب مرة ثانية أو اختار طابعة ثانية.", "Could not print on %p. Try again or choose another printer.", "نەتوانرا لەسەر %p چاپ بکرێت. دووبارە هەوڵ بدەوە یان چاپکەرێکی تر هەڵبژێرە." },
            ["t.pdf"] = new[] { "انحفظ %p", "Saved %p", "پاشەکەوت کرا %p" }, ["t.pdffail"] = new[] { "ما گدرنا نحفظ الملف.", "The file could not be saved.", "نەتوانرا فایلەکە پاشەکەوت بکرێت." },
            ["m.printers"] = new[] { "طابعات هاي الحاسبة", "Printers on this computer", "چاپکەرەکانی ئەم کۆمپیوتەرە" },
        };

        public static string T(string k) => All.TryGetValue(k, out var w) ? w[Lang == "en" ? 1 : Lang == "ku" ? 2 : 0] : k;
        public static Dictionary<string, string> Set() { var d = new Dictionary<string, string>(); foreach (var k in All.Keys) d[k] = T(k); return d; }
    }
}
