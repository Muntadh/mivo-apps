package com.mivoo.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.MimeTypeMap
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.ScriptHandler
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import java.io.File
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import org.json.JSONObject

/**
 * The Mivo system in the app's own window. The page is drawn by the web view; what a page cannot do on a phone is done here:
 * the camera reads barcodes, receipts go to the shop's printer, files are saved or sent, a finger opens the app, and there is
 * a screen for no internet. The page and the app talk through one small bridge (Bridge.kt).
 */
@SuppressLint("SetJavaScriptEnabled")
class MainActivity : AppCompatActivity() {
    private lateinit var root: FrameLayout
    /** papers are laid out here, behind the page: a view outside the window does not draw itself */
    lateinit var behind: FrameLayout; private set
    private lateinit var stage: FrameLayout
    private lateinit var foot: View
    private lateinit var head: View
    private var under = 0
    private var bar = 0
    private lateinit var web: WebView
    private lateinit var lock: AppLock
    private var offline: Offline? = null
    private var side: Side? = null
    private var scanner: Scanner? = null
    var dark = false; private set
    private var ready = false
    private lateinit var mark: LaunchMark
    private var markWord: ScriptHandler? = null
    private var failed = false
    private var waitingGo: String? = null
    private var waitingTap: String? = null
    private var online = true
    var whenBack: (() -> Unit)? = null

    // MARK: the window

    override fun onCreate(state: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(state)
        enableEdgeToEdge()
        // the phone's own picture is the plain ground: it goes at the first frame, and the logo starts to draw itself
        splash.setOnExitAnimationListener { it.remove(); bars(); start() }
        dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES

        root = FrameLayout(this).apply { setBackgroundColor(getColor(R.color.ground)) }
        foot = View(this); head = View(this)
        behind = FrameLayout(this)
        stage = FrameLayout(this) // no colour of its own: around it show the page's colour at the sides, the header's above and the bottom bar's below
        root.addView(behind, FrameLayout.LayoutParams(1, 1)) // one pixel is enough to stay attached; the paper itself is as wide as it needs
        root.addView(foot, FrameLayout.LayoutParams(MATCH_PARENT, 0, Gravity.BOTTOM))
        root.addView(head, FrameLayout.LayoutParams(MATCH_PARENT, 0, Gravity.TOP))
        root.addView(stage, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        behind.clipChildren = false
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, w ->
            val i = w.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val key = w.getInsets(WindowInsetsCompat.Type.ime()).bottom
            stage.setPadding(i.left, i.top, i.right, maxOf(i.bottom, key))
            under = i.bottom; foot(bar)
            head.layoutParams = head.layoutParams.apply { height = i.top }
            w
        }
        bars()

        lock = AppLock(this)
        mark = LaunchMark(this)
        root.addView(mark, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(lock.cover, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = goBack() })
        watchNetwork()

        waitingGo = intent.getStringExtra("go")
        open = WeakReference(this)
        if (state == null) tapped(intent)
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) || !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            // a phone whose web view was never updated: Mivo can't run on it as it is
            mark.gone()
            Offline(this).also { it.old(); stage.addView(it.view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
            return
        }
        lock.back(launching = true)
        // if the page never says that its first screen is drawn, the person still sees whatever is there
        root.postDelayed({ mark.leave(null) }, 12_000)
        root.postDelayed(::start, 700) // a window that Android opens without its own picture
    }

    /** the tries only: when each step of the opening came */
    private fun step(what: String) { if (BuildConfig.DEBUG) android.util.Log.i("mivoo", "opening: $what") }

    /** the logo first, then the page's engine: starting it holds the app's thread for a moment, and by then the logo no longer needs that thread */
    private fun start() {
        if (::web.isInitialized || isDestroyed) return
        step("logo"); mark.begin()
        val open = { if (!::web.isInitialized && !isDestroyed) { step("engine"); makeWeb(); web.loadUrl(HOME); step("page asked") } }
        mark.onGlass { root.post(open) }
    }

    private fun makeWeb() {
        web = WebView(this)
        dress(web)
        stage.addView(web, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun dress(w: WebView) {
        w.setBackgroundColor(Color.TRANSPARENT)
        w.overScrollMode = View.OVER_SCROLL_NEVER
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            textZoom = textZoom.coerceIn(100, 120) // larger letters are followed as far as the tables hold
            userAgentString = "$userAgentString MivoApp/${BuildConfig.VERSION_NAME}"
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION))
            WebSettingsCompat.setWebAuthenticationSupport(w.settings, WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_APP)
        // only Mivo's own pages, and the empty frames they write themselves, may ask the phone for anything
        WebViewCompat.addWebMessageListener(w, Bridge.NAME, OURS) { view, m, _, main, _ -> m.data?.let { heard(view, it, main) } }
        WebViewCompat.addDocumentStartJavaScript(w, Bridge.SCRIPT, OURS)
        // the page's own logo waits for the app's to land on it, at the opening only
        if (side == null && mark.there && mark.moves) markWord = WebViewCompat.addDocumentStartJavaScript(w, "if(window.top===window)window.__mvMark=1", OURS)
        w.webViewClient = Pages()
        w.webChromeClient = Chrome()
        w.setDownloadListener { url, agent, disposition, type, _ -> download(url, agent, disposition, type) }
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, false)
        if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)
    }

    override fun onConfigurationChanged(c: android.content.res.Configuration) { super.onConfigurationChanged(c); if (::root.isInitialized && scanner == null) bars() }

    /** the clock and the battery stand on the page's own colours */
    private fun bars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark
            // a phone on its side has no height to spare: the clock comes down with a finger from the top edge
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (resources.configuration.screenHeightDp < 480) hide(WindowInsetsCompat.Type.statusBars()) else show(WindowInsetsCompat.Type.statusBars())
        }
    }

    private fun watchNetwork() {
        val m = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val seen = HashSet<Network>()
        m.registerNetworkCallback(NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) = runOnUiThread { seen += n; online = true; if (failed) reload() }
            override fun onLost(n: Network) = runOnUiThread { seen -= n; online = seen.isNotEmpty(); offline?.set(online) }
        })
        online = m.activeNetwork != null
    }

    fun reload() {
        failed = false
        offline?.view?.visibility = View.GONE
        ready = false
        if (ours(web.url)) web.reload() else web.loadUrl(HOME)
    }

    private fun failedToOpen(noNet: Boolean) {
        failed = true; mark.gone()
        val o = offline ?: Offline(this).also { offline = it; stage.addView(it.view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
        o.set(online && !noNet)
        o.view.visibility = View.VISIBLE
    }

    private fun goBack() {
        scanner?.let { it.close(); return }
        side?.let { it.back(); return }
        if (lock.cover.visibility == View.VISIBLE || !ready || failed) { moveTaskToBack(true); return }
        web.evaluateJavascript("!!(window.__mvBack&&window.__mvBack())") {
            if (it == "true") return@evaluateJavascript
            // a customer goes from a shop back to the shops, and from there out of the app
            if (inStore(web.url) && Uri.parse(web.url).path != "/store" && web.canGoBack()) web.goBack() else moveTaskToBack(true)
        }
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i); i.getStringExtra("go")?.let(::go); tapped(i)
        if (BuildConfig.DEBUG) { i.getStringExtra("show")?.let(::show); i.getStringExtra("alert")?.let(::alert) }
    }
    override fun onStart() { super.onStart(); if (::web.isInitialized) lock.back(launching = false) }
    override fun onResume() { super.onResume(); whenBack?.let { whenBack = null; it() } ?: alertsChanged() }
    override fun onStop() { super.onStop(); lock.left(); CookieManager.getInstance().flush() }

    // MARK: talking to the page

    private fun tell(m: JSONObject) = web.evaluateJavascript("window.__mvApp&&window.__mvApp.on($m)", null)

    /** a shortcut from the app's icon: the cashier, the items, a new invoice */
    /** the tests only: puts the window's search box (i14), or a point of it (290), just under the top bar */
    private fun show(at: String) = web.evaluateJavascript(
        "(function(a){var m=document.getElementById('axmain'),y=+a.replace('i',''),i=a[0]=='i'&&[].find.call(m.querySelectorAll('input'),function(e){return e.offsetParent&&/^(text|search)$/.test(e.type)&&e.getBoundingClientRect().width>150});" +
            "if(i){while(i.parentElement&&i.parentElement.getBoundingClientRect().height<72)i=i.parentElement;y=m.scrollTop+i.getBoundingClientRect().top-m.getBoundingClientRect().top-y}m.scrollTop=y})(${JSONObject.quote(at)})", null)

    private fun go(place: String) {
        if (!ready) { waitingGo = place; return }
        if (BuildConfig.DEBUG && place.startsWith("w_")) { // the tests only: any window by its name
            web.postDelayed({ web.evaluateJavascript("window.__mvGo&&__mvGo(${JSONObject.quote(place)})", null) }, 1500); return
        }
        tell(JSONObject().put("t", "go").put("k", place))
    }

    // MARK: alerts

    private var toldAlerts = ""
    private fun tellAlerts(m: JSONObject) { toldAlerts = m.toString(); tell(m) }
    /** the phone's own switch for alerts, or this phone's token, may have changed while Mivo was away */
    fun alertsChanged() { if (Alerts.there && ready) Alerts.state(this) { if (it.toString() != toldAlerts) tellAlerts(it) } }
    private fun alert(what: String) { when (what) { "ask" -> Alerts.ask(this, ::tellAlerts); "off" -> Alerts.off(this, ::tellAlerts); "settings" -> Alerts.settings(this, ::tellAlerts)
        "show" -> if (BuildConfig.DEBUG) Alerts.show(this, "order", "طلب جديد من متجرك", "أحمد علي طلب ثلاجة 16 قدم، والتوصيل لزيونة.", null) } } // the tries only
    /** an alert was tapped: its window opens once the page is there */
    private fun tapped(i: Intent?) { Alerts.tapped(i)?.let { i?.removeExtra("k"); if (ready) tellTapped(it) else waitingTap = it } }
    private fun tellTapped(kind: String) = tell(JSONObject().put("t", "go").put("k", kind).put("from", "push"))

    private fun tellLock() { lock.kind?.let { tell(JSONObject().put("t", "lock").put("on", lock.on).put("kind", it)) } }

    /** the strip under the page, as high as the phone's own and the page's bottom bar together */
    private fun foot(barHeight: Int) { bar = barHeight; foot.layoutParams = foot.layoutParams.apply { height = under + bar } }

    private fun rgb(m: JSONObject, k: String) = m.optJSONArray(k)?.let { Color.rgb(it.optInt(0), it.optInt(1), it.optInt(2)) }

    private fun heard(from: WebView, data: String, main: Boolean) {
        val m = runCatching { JSONObject(data) }.getOrNull() ?: return
        when (m.optString("t")) {
            "print" -> { PrintJob.start(this, m.optString("html"), m.optString("title"), m.optString("page")); return }
            "file" -> { made(m.optString("name"), m.optString("type"), m.optString("data")); return }
        }
        if (from !== web || !main) return
        when (m.optString("t")) {
            "hello" -> { tellLock(); Alerts.state(this, ::tellAlerts) }
            "push" -> alert(m.optString("do"))
            "ready" -> { step("ready ${m.opt("logo")}"); ready = true; val at = m.optJSONObject("logo"); if (at != null) mark.land(web, at) else mark.leave(web); markWord?.remove(); markWord = null
                waitingGo?.let { waitingGo = null; go(it) }; waitingTap?.let { waitingTap = null; tellTapped(it) } }
            "bars" -> {
                val before = Words.lang; Words.lang = m.optString("lang")
                if (Words.lang != before && Alerts.there) Alerts.channels(this)
                val c = Color.rgb(m.optInt("r"), m.optInt("g"), m.optInt("b"))
                dark = m.optBoolean("dark")
                head.setBackgroundColor(c); root.setBackgroundColor(rgb(m, "page") ?: c); foot.setBackgroundColor(rgb(m, "foot") ?: c); foot(m.optInt("bar"))
                bars()
            }
            "edge" -> { rgb(m, "page")?.let(root::setBackgroundColor); rgb(m, "foot")?.let(foot::setBackgroundColor); foot(m.optInt("bar")) }
            "scan" -> scan(m.optBoolean("many"))
            "got" -> scanner?.got(m.optBoolean("ok"), m.optString("text").take(120))
            "lock" -> lock.change(m.optBoolean("on")) { tellLock() }
        }
    }

    private fun scan(many: Boolean) {
        if (scanner != null) return
        val s = Scanner(this, many, { code -> tell(JSONObject().put("t", "code").put("v", code)) }) {
            scanner?.let { root.removeView(it) }; scanner = null; bars()
        }
        scanner = s
        root.addView(s, root.indexOfChild(lock.cover), FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        ViewCompat.requestApplyInsets(s)
        WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
    }

    // MARK: asking the person

    private var answer: ((Boolean) -> Unit)? = null
    private val asker = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        // near enough counts as a yes for the place: the page itself says when it is not exact enough
        val ok = r.isNotEmpty() && (r.values.all { it } || r[Manifest.permission.ACCESS_COARSE_LOCATION] == true)
        answer.also { answer = null }?.invoke(ok)
    }
    fun has(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    fun allow(vararg p: String, done: (Boolean) -> Unit) {
        if (p.all(::has)) { done(true); return }
        answer?.invoke(false)
        answer = done
        asker.launch(arrayOf(*p))
    }

    fun say(s: String) {
        val b = Snackbar.make(root, s, Snackbar.LENGTH_LONG)
        b.view.layoutDirection = if (Words.rightToLeft) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        b.view.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)?.apply { maxLines = 4; textSize = 15f }
        Ui.letters(b.view); b.show()
    }

    private fun dialog(message: String) = MaterialAlertDialogBuilder(Ui.themed(this, dark)).setMessage(message)

    // MARK: files

    private var picking: ValueCallback<Array<Uri>>? = null
    private var photo: Uri? = null
    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val got = WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data)
        val many = r.data?.clipData?.let { c -> Array(c.itemCount) { c.getItemAt(it).uri } }
        val shot = photo?.takeIf { r.resultCode == Activity.RESULT_OK && got.isNullOrEmpty() }
        picking?.onReceiveValue(many ?: got?.takeIf { it.isNotEmpty() } ?: shot?.let { arrayOf(it) })
        picking = null; photo = null
    }

    private fun choose(p: WebChromeClient.FileChooserParams, withCamera: Boolean) {
        val pick = p.createIntent().apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            if (p.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            // ".xlsx,.csv" is not a kind Android knows, so it is turned into one
            val kinds = p.acceptTypes.flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }
                .map { if (it.startsWith(".")) MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.drop(1).lowercase()) ?: "*/*" else it }.distinct()
            if (kinds.size == 1) type = kinds[0] else if (kinds.isNotEmpty()) { type = "*/*"; if ("*/*" !in kinds) putExtra(Intent.EXTRA_MIME_TYPES, kinds.toTypedArray()) }
        }
        val shoot = if (withCamera) Intent(MediaStore.ACTION_IMAGE_CAPTURE).let { i ->
            val f = File(folder(), "photo.jpg")
            photo = FileProvider.getUriForFile(this, "$packageName.files", f)
            i.putExtra(MediaStore.EXTRA_OUTPUT, photo).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else null
        try {
            picker.launch(when {
                shoot != null && p.isCaptureEnabled -> shoot
                shoot != null -> Intent.createChooser(pick, null).putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(shoot))
                else -> pick
            })
        } catch (_: ActivityNotFoundException) { picking?.onReceiveValue(null); picking = null; photo = null }
    }

    /** each file gets a folder of its own, so two with one name never meet */
    private fun folder() = File(File(cacheDir, "files"), SystemClock.elapsedRealtimeNanos().toString(36)).apply { mkdirs() }
    private fun clean(name: String) = name.replace(Regex("""[/\\:?%*|"<>\n\r\t]"""), "-").trim('.', ' ').take(100).ifEmpty { "mivo" }

    private fun made(name: String, type: String, data: String) {
        val b = runCatching { Base64.decode(data, Base64.DEFAULT) }.getOrNull() ?: return say(Words.t("file.bad"))
        val f = File(folder(), clean(name))
        f.writeBytes(b)
        offer(f, type.substringBefore(';'))
    }

    private fun download(url: String, agent: String, disposition: String?, type: String?) {
        if (!ours(url)) { leave(Uri.parse(url)); return }
        Thread {
            val f = runCatching {
                val c = URL(url).openConnection() as HttpURLConnection
                c.setRequestProperty("User-Agent", agent)
                CookieManager.getInstance().getCookie(url)?.let { c.setRequestProperty("Cookie", it) }
                c.connectTimeout = 15000; c.readTimeout = 60000; c.instanceFollowRedirects = false
                check(c.responseCode == 200)
                val star = Regex("""filename\*=UTF-8''([^;]+)""", RegexOption.IGNORE_CASE).find(disposition ?: "")?.groupValues?.get(1)?.let { URLDecoder.decode(it, "UTF-8") }
                File(folder(), clean(star ?: android.webkit.URLUtil.guessFileName(url, disposition, type))).also { t -> c.inputStream.use { i -> t.outputStream().use { i.copyTo(it) } } }
            }.getOrNull()
            runOnUiThread { if (f == null) say(Words.t("file.bad")) else offer(f, type ?: "") }
        }.start()
    }

    private var saving: File? = null
    private val saver = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val to = r.data?.data; val f = saving; saving = null
        if (r.resultCode == Activity.RESULT_OK && to != null && f != null)
            say(Words.t(if (runCatching { contentResolver.openOutputStream(to, "w")!!.use { o -> f.inputStream().use { it.copyTo(o) } } }.isSuccess) "file.saved" else "file.bad"))
    }

    private fun kindOf(f: File, said: String) = said.ifBlank { null } ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "application/octet-stream"

    /** what to do with a file Mivo made: open it, send it (WhatsApp, email…) or keep it on the phone */
    private fun offer(f: File, said: String) {
        val type = kindOf(f, said)
        val c = Ui.themed(this, dark)
        val col = Ui.column(c, 10)
        lateinit var sheet: Dialog
        col.addView(Ui.title(c, f.name).apply { setPadding(0, 0, 0, Ui.dp(c, 8)); textSize = 17f; isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE })
        col.addView(Ui.button(c, Words.t("file.share"), R.drawable.ic_pdf, main = true) { sheet.dismiss(); share(f, type) })
        col.addView(Ui.button(c, Words.t("file.open"), R.drawable.ic_open) {
            sheet.dismiss()
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri(f), type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try { startActivity(i) } catch (_: ActivityNotFoundException) { say(Words.t("file.none")) }
        })
        col.addView(Ui.button(c, Words.t("file.save"), R.drawable.ic_save) {
            sheet.dismiss(); saving = f
            try { saver.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type).putExtra(Intent.EXTRA_TITLE, f.name)) }
            catch (_: ActivityNotFoundException) { saving = null; share(f, type) }
        })
        sheet = Ui.sheet(c, col).apply { show() }
    }

    private fun uri(f: File) = FileProvider.getUriForFile(this, "$packageName.files", f)

    fun share(f: File, type: String) {
        val u = uri(f)
        val i = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_SUBJECT, f.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = android.content.ClipData.newRawUri(f.name, u)
        startActivity(Intent.createChooser(i, null))
    }

    // MARK: navigation

    /** other sites, WhatsApp, phone numbers and email open outside the app */
    private fun leave(u: Uri) {
        if ((u.scheme ?: "").lowercase() !in listOf("https", "http", "tel", "mailto", "sms", "smsto", "whatsapp", "geo", "market")) return
        val i = Intent(if (u.scheme.equals("tel", true)) Intent.ACTION_DIAL else Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { startActivity(i) } catch (_: ActivityNotFoundException) { say(Words.t("leave.none")) }
    }

    /** the privacy policy, the help and the like open over the system, with a way back */
    private fun openSide(u: Uri) { side?.close(); side = Side(u) }

    private inner class Side(u: Uri) {
        private val c = Ui.themed(this@MainActivity, dark)
        val page = WebView(this@MainActivity).also(::dress)
        val name = Ui.title(c, "").apply { textSize = 17f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        private val all = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(c.getColor(R.color.sheet)); isClickable = true; Ui.direction(this)
            val top = LinearLayout(c).apply {
                gravity = Gravity.CENTER_VERTICAL; setPaddingRelative(Ui.dp(c, 20), Ui.dp(c, 6), Ui.dp(c, 8), Ui.dp(c, 6))
                addView(name, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(com.google.android.material.button.MaterialButton(c, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
                    id = R.id.side_done; text = Words.t("done"); typeface = Ui.font(c, true); textSize = 16f; isAllCaps = false; letterSpacing = 0f; minHeight = Ui.dp(c, 48); setOnClickListener { close() }
                }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            }
            addView(top, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(page, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        init { stage.addView(all, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); page.loadUrl(u.toString()) }
        fun back() { if (page.canGoBack()) page.goBack() else close() }
        fun close() { if (side === this) side = null; stage.removeView(all); page.destroy() }
    }

    private inner class Pages : WebViewClient() {
        override fun shouldOverrideUrlLoading(w: WebView, r: WebResourceRequest): Boolean {
            val u = r.url
            if (!r.isForMainFrame) return false
            if (!ours(u.toString())) { leave(u); return true }
            val path = u.path ?: "/"
            // the site opens the store as the whole app for a customer (/store?app=1); otherwise a shop's page is a page over the system
            if (w === web && inStore(u.toString())) { if (inStore(w.url) || u.getQueryParameter("app") != null) return false; openSide(u); return true }
            if (w === web && SIDE.any { path == it || path.startsWith("$it/") || path == "$it.html" }) { openSide(u); return true }
            if (w !== web && path == "/") { side?.close(); return true } // the side page's own way home closes it
            return false
        }
        override fun onPageStarted(w: WebView, url: String?, icon: Bitmap?) { if (w === web) ready = false }
        override fun onPageFinished(w: WebView, url: String?) { if (w === side?.page) side?.name?.text = w.title?.substringBefore(" — ") ?: "" else if (w === web && !failed) w.postDelayed({ mark.leave(null) }, 6000) }
        override fun onReceivedError(w: WebView, r: WebResourceRequest, e: WebResourceError) {
            if (!r.isForMainFrame) return
            if (w === web) failedToOpen(e.errorCode == ERROR_HOST_LOOKUP || e.errorCode == ERROR_CONNECT && !online) else { side?.close(); say(Words.t("off.title")) }
        }
        override fun onReceivedHttpError(w: WebView, r: WebResourceRequest, e: WebResourceResponse) { if (w === web && r.isForMainFrame && e.statusCode >= 500) failedToOpen(false) }
        /** Android took the page's memory back: it starts again where the server and the offline copy left it */
        override fun onRenderProcessGone(w: WebView, d: RenderProcessGoneDetail): Boolean {
            if (w !== web) { side?.close(); return true }
            scanner?.close(); side?.close()
            stage.removeView(web); web.destroy(); ready = false
            makeWeb(); web.loadUrl(HOME)
            return true
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onCreateWindow(w: WebView, isDialog: Boolean, gesture: Boolean, m: Message): Boolean {
            // a link that asks for a window of its own: the address comes with the first load
            val t = WebView(this@MainActivity)
            t.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(x: WebView, r: WebResourceRequest): Boolean {
                    if (ours(r.url.toString())) openSide(r.url) else leave(r.url)
                    x.post { x.destroy() }; return true
                }
            }
            (m.obj as WebView.WebViewTransport).webView = t
            m.sendToTarget()
            return true
        }
        override fun onShowFileChooser(w: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
            picking?.onReceiveValue(null)
            picking = cb
            val pictures = p.acceptTypes.any { it.contains("image") } && packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
            if (pictures) allow(Manifest.permission.CAMERA) { choose(p, it) } else choose(p, false)
            return true
        }
        // the camera and the microphone inside the page: Mivo's own pages only, and Android asks the person first
        override fun onPermissionRequest(r: PermissionRequest) {
            val need = r.resources.mapNotNull { when (it) { PermissionRequest.RESOURCE_VIDEO_CAPTURE -> Manifest.permission.CAMERA; PermissionRequest.RESOURCE_AUDIO_CAPTURE -> Manifest.permission.RECORD_AUDIO; else -> null } }
            if (!ours(r.origin.toString()) || need.isEmpty()) { r.deny(); return }
            allow(*need.toTypedArray()) { if (it) r.grant(r.resources) else r.deny() }
        }
        override fun onGeolocationPermissionsShowPrompt(origin: String, cb: GeolocationPermissions.Callback) {
            if (!ours(origin)) { cb.invoke(origin, false, false); return }
            allow(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) { cb.invoke(origin, it, false) }
        }
        override fun onJsAlert(w: WebView, u: String?, m: String, r: JsResult): Boolean {
            dialog(m).setPositiveButton(Words.t("ok"), null).setOnDismissListener { r.confirm() }.show(); return true
        }
        override fun onJsConfirm(w: WebView, u: String?, m: String, r: JsResult): Boolean {
            var ok = false
            dialog(m).setPositiveButton(Words.t("ok")) { _, _ -> ok = true }.setNegativeButton(Words.t("cancel"), null).setOnDismissListener { if (ok) r.confirm() else r.cancel() }.show(); return true
        }
        override fun onJsPrompt(w: WebView, u: String?, m: String, value: String?, r: JsPromptResult): Boolean {
            val b = dialog(m); val t = EditText(b.context).apply { setText(value) }; var ok = false
            val box = FrameLayout(b.context).apply { setPadding(Ui.dp(context, 22), 0, Ui.dp(context, 22), 0); addView(t) }
            b.setView(box).setPositiveButton(Words.t("ok")) { _, _ -> ok = true }.setNegativeButton(Words.t("cancel"), null)
                .setOnDismissListener { if (ok) r.confirm(t.text.toString()) else r.cancel() }.show(); return true
        }
    }

    /** what the app shows instead of the browser's error page */
    private inner class Offline(c0: Context) {
        private val c = Ui.themed(this@MainActivity, dark)
        private var press: () -> Unit = { reload() }
        private val icon = ImageView(c0).apply { setColorFilter(c.getColor(R.color.ink_soft)) }
        private val title = Ui.title(c, "").apply { gravity = Gravity.CENTER }
        private val body = Ui.body(c, "").apply { gravity = Gravity.CENTER; textSize = 16f }
        private val again = Ui.button(c, Words.t("off.retry"), main = true) { press() }.apply { id = R.id.retry }
        val view: View = FrameLayout(c).apply {
            setBackgroundColor(c.getColor(R.color.ground)); isClickable = true
            val col = Ui.column(c).apply { gravity = Gravity.CENTER_HORIZONTAL }
            col.addView(icon, LinearLayout.LayoutParams(Ui.dp(c, 56), Ui.dp(c, 56)).apply { bottomMargin = Ui.dp(c, 20) })
            col.addView(title); col.addView(body, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = Ui.dp(c, 10); bottomMargin = Ui.dp(c, 28) })
            col.addView(again, LinearLayout.LayoutParams(Ui.dp(c, 220), Ui.dp(c, 54)))
            addView(col, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER).apply { setMargins(Ui.dp(c, 32), 0, Ui.dp(c, 32), 0) })
        }
        fun set(online: Boolean) {
            icon.setImageResource(if (online) R.drawable.ic_cloud else R.drawable.ic_offline)
            title.text = Words.t(if (online) "off.server" else "off.title"); body.text = Words.t(if (online) "off.serverBody" else "off.body"); again.text = Words.t("off.retry")
        }
        fun old() {
            icon.setImageResource(R.drawable.ic_cloud); title.text = Words.t("old.title"); body.text = Words.t("old.body"); again.text = Words.t("old.go")
            press = { leave(Uri.parse("market://details?id=com.google.android.webview")) }
        }
    }

    companion object {
        /** the window that is open now, if any */
        var open: WeakReference<MainActivity>? = null; private set
        const val HOME = "https://mivoo.cloud/?app=android"
        private val OURS = setOf("https://mivoo.cloud", "https://www.mivoo.cloud")
        /** pages that are not the system itself */
        private val SIDE = listOf("/privacy", "/terms", "/help", "/delete-account", "/statement", "/menu", "/queue")
        private fun inStore(u: String?) = ours(u) && Uri.parse(u).path.let { it == "/store" || it == "/store.html" || it?.startsWith("/store/") == true }
        fun ours(u: String?) = u != null && runCatching { Uri.parse(u) }.getOrNull()?.let { it.scheme == "https" && it.host?.lowercase() in setOf("mivoo.cloud", "www.mivoo.cloud") && (it.port == -1 || it.port == 443) } == true
    }
}
