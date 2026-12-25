package com.mivoo.tries

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import java.net.URL
import java.security.cert.X509Certificate
import java.util.regex.Pattern
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** Tries the app the way a person does, against a made-up shop (test/server.mjs), and photographs each step. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class MivoTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.context
    private val d = UiDevice.getInstance(ins)
    private val shots = File(app.getExternalFilesDir(null), "shots").apply { mkdirs() }

    // the store's street never stands quite still, so waiting for a quiet screen would take for ever
    @Before fun start() { Configurator.getInstance().waitForIdleTimeout = 1000; d.wakeUp(); d.setOrientationNatural() }

    private fun ctl(what: String) {
        // the computer the emulator runs on; its certificate is made for this run only
        val any = object : X509TrustManager {
            override fun checkClientTrusted(c: Array<X509Certificate>, a: String) = Unit
            override fun checkServerTrusted(c: Array<X509Certificate>, a: String) = Unit
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
        }
        val c = URL("https://10.0.2.2/__ctl/$what").openConnection() as HttpsURLConnection
        c.sslSocketFactory = SSLContext.getInstance("TLS").apply { init(null, arrayOf(any), null) }.socketFactory
        c.hostnameVerifier = HostnameVerifier { _, _ -> true }
        assertTrue("the stand-in site answers", c.inputStream.reader().readText().contains("signed"))
    }
    @get:Rule val name = TestName()
    private fun open(go: String? = null) {
        d.executeShellCommand("am start -S -W -n com.mivoo.app/.MainActivity" + (go?.let { " --es go $it" } ?: ""))
    }
    private fun shot(name: String, wait: Long = 1200) { Thread.sleep(wait); File(shots, "$name.png").let { it.parentFile!!.mkdirs(); d.takeScreenshot(it) } }
    private fun has(s: BySelector, ms: Long = 30000): UiObject2? = d.wait(Until.findObject(s), ms)
    private fun need(s: BySelector, why: String, ms: Long = 30000): UiObject2 = has(s, ms) ?: run { shot("FAILED-${name.methodName}"); runCatching { d.dumpWindowHierarchy(File(shots, "FAILED-${name.methodName}.xml")) }; throw AssertionError(why) }
    private fun words(w: String): BySelector = By.text(Pattern.compile(".*(" + w + ").*", Pattern.DOTALL))
    private fun id(i: String) = By.res("com.mivoo.app", i)
    /** the first opening asks which side the person is on; the sign-in stands behind the question */
    private fun business() { has(words("شركة أو محل"), 6000)?.click(); Thread.sleep(1200) }
    private fun shop() = need(words("النخبة|Nukhba|أبو علي|Abu Ali"), "the shop opens", 45000)

    @Test fun t1_FirstOpenWithoutInternet() {
        ctl("up"); ctl("out"); ctl("down")
        open()
        val again = need(id("retry"), "a screen of the app's own, not an error page", 60000)
        shot("t-offline")
        ctl("up"); again.click()
        need(words("أنت شركة لو زبون"), "the first screen asks which side", 60000); shot("t-choice", 2500)
        business()
        need(By.clazz("android.widget.EditText"), "a business comes to the sign-in")
        shot("t-signin", 2500)
        assertTrue("no prices", d.findObjects(words("72,000|جرّب مجان|باقة")).isEmpty())
        need(words("سياسة الخصوصية"), "the policy is offered").click()
        need(words("البيانات التي نحفظها"), "the policy opens over the app")
        shot("t-privacy")
        d.pressBack()
        need(By.clazz("android.widget.EditText"), "back closes it")
    }

    @Test fun t2_SignInAndBack() {
        ctl("up"); ctl("out"); ctl("ar"); ctl("light")
        open()
        need(By.clazz("android.widget.EditText"), "sign-in", 60000)
        business()
        val box = d.findObjects(By.clazz("android.widget.EditText"))
        box[0].text = "mivo.demo"; box[1].text = "made-up-1"
        need(words("متابعة"), "the way in").click()
        shop(); shot("t-first-screen", 2500)
        open("w_reports")
        shop(); need(words("Excel"), "the reports").click()
        val send = need(By.text("إرسال"), "the file is offered")
        shot("t-file")
        d.pressBack(); assertTrue(send.let { d.wait(Until.gone(By.text("إرسال")), 5000) })
        d.pressBack() // from the reports to the first screen
        need(words("بعت اليوم|بعت شي اليوم"), "back goes to the first screen", 10000)
        d.pressBack()
        assertTrue("back leaves the app from its first screen", d.wait(Until.gone(By.pkg("com.mivoo.app").depth(0)), 8000))
    }

    /** the one who chose «customer»: the store fills the app, back leaves it, and the way to the system stays open */
    @Test fun t6_Customer() {
        ctl("up"); ctl("out"); ctl("ar"); ctl("light"); ctl("shop")
        open()
        d.executeShellCommand("sleep 12"); d.executeShellCommand("screencap -p /sdcard/Android/data/com.mivoo.tries/files/shots/t-store-early.png")
        need(words("أضف للسلة"), "the store opens", 60000)
        shot("t-store", 4000)
        assertTrue("the store is not a page over the system", d.findObject(id("side_done")) == null)
        d.setOrientationLeft(); shot("t-store-sideways", 3000)
        d.setOrientationNatural(); Thread.sleep(2000)
        need(words("شركة لو زبون"), "the way to the system").click()
        need(words("شركة أو محل"), "the question again", 60000).click()
        need(By.clazz("android.widget.EditText"), "the system's sign-in", 60000); shot("t-store-to-system", 2500)
        d.pressBack()
        assertTrue("back leaves the app", d.wait(Until.gone(By.pkg("com.mivoo.app").depth(0)), 8000))
    }

    /** the very first opening: which side, then the sign-in with a way to open an account, and no price anywhere */
    @Test fun t8_FirstChoice() {
        d.executeShellCommand("pm clear com.mivoo.app")
        ctl("up"); ctl("out"); ctl("ar"); ctl("light")
        open()
        need(words("أنت شركة لو زبون"), "the choice is the first screen", 60000); shot("t-choice", 2500)
        d.setOrientationLeft(); shot("t-choice-sideways", 3000); d.setOrientationNatural(); Thread.sleep(1500)
        need(words("شركة أو محل"), "a business").click()
        need(By.clazz("android.widget.EditText"), "the sign-in"); shot("t-choice-signin", 2000)
        need(words("أنشئ حساب|إنشاء حساب|سجّل|سوّي حساب|حساب جديد"), "the way to open an account").click()
        shot("t-signup", 3000)
        assertTrue("no prices in the sign-up", d.findObjects(words("72,000|144,000|432,000|جرّب مجان|تجربة مجانية")).isEmpty())
        open(); need(words("أنت شركة لو زبون"), "every opening asks while nobody is signed in", 60000)
        need(words("أتسوق من محلات"), "a customer").click()
        need(words("أضف للسلة"), "the store opens", 60000); shot("t-choice-store", 3000)
    }

    /** alerts: the phone is asked only when the person turns them on, and a tapped alert opens the app */
    @Test fun t9_Alerts() {
        ctl("up"); ctl("in"); ctl("ar"); ctl("light")
        open(); shop(); Thread.sleep(2000)
        assertTrue("the opening asks for nothing", d.findObjects(By.pkg(Pattern.compile(".*permissioncontroller"))).isEmpty())
        d.executeShellCommand("am start -n com.mivoo.app/.MainActivity --es alert ask")
        need(By.res(Pattern.compile(".*:id/permission_allow_button")), "the phone asks").also { shot("t-alert-ask") }.click()
        Thread.sleep(1500)
        d.executeShellCommand("am start -n com.mivoo.app/.MainActivity --es alert show"); Thread.sleep(1500)
        d.pressHome(); d.openNotification()
        val n = need(words("طلب جديد من متجرك"), "the alert is shown"); shot("t-alert"); n.click()
        shop(); shot("t-alert-open", 3500)
    }

    /** the phone turned on its side: nothing under the camera hole or the rounded corners, and the work still fits */
    @Test fun t7_Sideways() {
        ctl("up"); ctl("out"); ctl("ar"); ctl("light")
        open(); need(By.clazz("android.widget.EditText"), "sign-in", 60000); business()
        d.setOrientationLeft(); shot("t-side-signin", 3000)
        d.setOrientationNatural(); ctl("in")
        for (s in listOf("cash", "dash", "w_parties", "items")) {
            open(s); shop(); d.setOrientationLeft(); shot("t-side-$s", 3500)
            d.setOrientationNatural(); Thread.sleep(1000)
        }
        ctl("dark"); open("dash"); shop(); d.setOrientationRight(); shot("t-side-night", 3500); ctl("light"); d.setOrientationNatural()
    }

    @Test fun t3_Scan() {
        ctl("up"); ctl("in"); ctl("ar"); ctl("light")
        open("cash"); shop()
        need(words("امسح الباركود بالكاميرا"), "the camera button").click()
        need(id("scanner_close"), "the camera opens", 15000)
        shot("t-scanner", 5000)
        shot("t-scanner-2", 4000)
        need(id("scanner_close"), "still open").click()
        assertTrue(d.wait(Until.gone(id("scanner_close")), 8000))
        shot("t-cart")
    }

    private fun ask(no: String, paper: String) {
        open("sale"); shop()
        need(words(no), "the invoice", 45000).click()
        Thread.sleep(2000) // the page rolls to the invoice
        need(words(paper), "its paper").click()
    }

    @Test fun t4_Print() {
        ctl("up"); ctl("in"); ctl("ar"); ctl("light")
        ask("#172", "80 ملم")
        need(id("print_receipt"), "the app takes over printing", 20000)
        shot("t-print-ask")
        d.findObject(id("print_receipt")).click()
        val ip = need(id("printer_ip"), "the printer is asked for once")
        ip.text = "10.0.2.2"
        shot("t-printer")
        need(id("printer_test"), "a test page").click()
        need(words("راح الوصل"), "the test page went")
        shot("t-printed")
        need(id("printer_save"), "save").click()
        has(words("راح الوصل"), 15000) // it is said for a moment only; the printer itself says what arrived (try.sh)
        Thread.sleep(4000)
        // the second one goes by itself
        ask("#171", "80 ملم")
        has(words("راح الوصل"), 15000) // said for a moment only, like the first; the printer's own count of receipts is the proof (try.sh)
        shot("t-direct"); Thread.sleep(3000)
        // A4: to Android's own printing, and as a PDF
        ask("#172", "طباعة A4")
        need(id("print_other"), "A4").click()
        assertTrue("Android's print screen", d.wait(Until.hasObject(By.pkg("com.android.printspooler")), 20000))
        shot("t-print-system", 8000)
        d.pressBack()
        ask("#171", "طباعة A4")
        need(id("print_pdf"), "A4").click()
        assertTrue("the PDF is offered to other apps", d.wait(Until.hasObject(By.pkg(Pattern.compile("com.android.intentresolver|android"))), 40000))
        shot("t-share", 4000)
    }

    /** the phone has the code 1234 (the workflow sets it) */
    @Test fun t5_Lock() {
        ctl("up"); ctl("in"); ctl("ar"); ctl("light")
        open("dash"); shop(); Thread.sleep(2500)
        d.findObjects(By.clazz("android.widget.Button")).first { it.text == "أ" || (it.text ?: "").contains("أبو علي") || (it.contentDescription ?: "").contains("أبو علي") }.click()
        need(words("قفل التطبيق"), "the lock is offered").click()
        pin(); shot("t-lock-on")
        open("cash")
        need(By.clazz("android.widget.EditText").pkg("com.android.systemui"), "the phone asks who it is", 20000)
        shot("t-locked")
        pin()
        need(words("امسح الباركود بالكاميرا"), "the code opens it", 40000)
        shot("t-unlocked")
    }
    private fun pin() {
        need(By.pkg("com.android.systemui").clazz("android.widget.EditText"), "the phone's own screen", 15000)
        d.executeShellCommand("input text 1234"); d.executeShellCommand("input keyevent 66"); Thread.sleep(2500)
    }

    // the pictures of the store: run by name, after the workflow has given the emulator the size of a phone or a tablet
    private fun pictures(lang: String) {
        val dir = InstrumentationRegistry.getArguments().getString("dir") ?: "phone"
        ctl("up"); ctl("in"); ctl(lang); ctl("light")
        // on a phone the picture starts where the work is; a tablet shows the whole window
        for ((screen, file, at) in listOf(Triple("dash", "1-home", "135"), Triple("cash", "2-cashier", "i14"), Triple("items", "3-items", "i14"), Triple("w_parties", "5-debts", "i66"), Triple("w_reports", "6-profit", "340"))) {
            open(screen); shop(); Thread.sleep(3500)
            if (dir == "phone") d.executeShellCommand("am start -n com.mivoo.app/.MainActivity --es show $at")
            shot("$dir/$lang/$file", 2500)
        }
        open("sale"); shop()
        val sale = words("#172")
        if (has(sale, 8000) == null) { d.executeShellCommand("am start -n com.mivoo.app/.MainActivity --es show i14"); Thread.sleep(1500) }
        need(sale, "the invoice", 45000).click(); shot("$dir/$lang/4-invoice", 2500)
        ctl("dark"); open("dash"); shop(); Thread.sleep(3500)
        if (dir == "phone") d.executeShellCommand("am start -n com.mivoo.app/.MainActivity --es show 135")
        shot("$dir/$lang/7-night", 2500)
        ctl("light"); ctl("ar")
    }
    @Test fun p1_Arabic() = pictures("ar")
    @Test fun p2_English() = pictures("en")
}
