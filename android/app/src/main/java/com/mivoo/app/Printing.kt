package com.mivoo.app

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PdfFile
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintManager
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.io.File
import kotlin.math.ceil

/**
 * Prints what the page asked to print. A receipt goes straight to the shop's 80 or 58 mm printer; anything goes to a printer
 * Android knows (HP, Epson, Canon… through their own print services), or out as a PDF.
 */
@SuppressLint("SetJavaScriptEnabled")
class PrintJob private constructor(private val a: MainActivity, html: String, title: String, page: String) {
    private val paper = Paper(html, page)
    private val name = title.ifBlank { "Mivo" }.replace(Regex("""[/\\:?%*|"<>\n\r\t]"""), "-").take(80)
    private val web = WebView(a)
    private var sheet: BottomSheetDialog? = null
    private var tall = 0f // millimetres of text, for paper that is as long as its text

    init {
        web.settings.apply { javaScriptEnabled = true; textZoom = 100; allowFileAccess = false; allowContentAccess = false } // the paper itself may run nothing (Bridge.snap); this is for measuring it
        web.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        web.isFocusable = false
        web.webViewClient = object : WebViewClient() {
            private var ended = false
            override fun shouldOverrideUrlLoading(w: WebView, r: WebResourceRequest) = true
            override fun onPageFinished(w: WebView, url: String?) { if (!ended) { ended = true; settle(12) } }
        }
        val css = (paper.width - 2 * paper.margin) * 96 / 25.4f
        a.behind.addView(web, FrameLayout.LayoutParams(ceil(css * a.resources.displayMetrics.density).toInt(), 1200))
        web.loadDataWithBaseURL(MainActivity.HOME, Paper.without(html), "text/html", "utf-8", null)
    }

    /** the fonts and the company's logo arrive a moment after the text */
    private fun settle(more: Int) {
        web.evaluateJavascript("(function(){var d=document;return (d.fonts.status==='loaded'&&[].every.call(d.images,function(x){return x.complete}))?Math.ceil(Math.max(d.body.scrollHeight,d.body.getBoundingClientRect().bottom)):-1})()") { r ->
            val h = r?.toFloatOrNull() ?: -1f
            if (h < 0 && more > 0) web.postDelayed({ settle(more - 1) }, 200)
            else { tall = maxOf(h, 60f) * 25.4f / 96; choose() }
        }
    }

    private fun choose() {
        val rp = ReceiptPrinter.kept(a)
        if (paper.receipt && rp != null && rp.direct) { receipt(rp); return }
        val c = Ui.themed(a, a.dark)
        val col = Ui.column(c, 10)
        col.addView(Ui.title(c, name).apply { setPadding(0, 0, 0, Ui.dp(c, 8)) })
        var taken = false
        fun go(what: () -> Unit) { taken = true; sheet?.dismiss(); what() }
        if (paper.receipt) {
            col.addView(Ui.button(c, if (rp != null) Words.t("rp.printer") + " · " + rp.name else Words.t("rp.set"), R.drawable.ic_receipt, main = true) {
                go { if (rp != null) receipt(rp) else setUp(true) }
            }.apply { id = R.id.print_receipt })
        }
        col.addView(Ui.button(c, Words.t(if (paper.receipt) "print.other" else "print"), R.drawable.ic_print, main = !paper.receipt) { go { system() } }.apply { id = R.id.print_other })
        col.addView(Ui.button(c, Words.t("pdf"), R.drawable.ic_pdf) { go { send() } }.apply { id = R.id.print_pdf })
        if (paper.receipt && rp != null) col.addView(Ui.button(c, Words.t("rp.change"), R.drawable.ic_settings) { go { setUp(false) } })
        sheet = Ui.sheet(c, col).apply { setOnDismissListener { if (!taken) finish() }; show() }
    }

    private fun setUp(thenPrint: Boolean) = PrinterSetup(a) { saved -> if (saved != null && thenPrint) receipt(saved) else finish() }.show()

    private fun mils(mm: Float) = (mm / 25.4f * 1000).toInt()

    /** whole: the paper with its margins, for people. Not whole: only the text, for a receipt printer, which has margins of its own */
    private fun how(whole: Boolean, spare: Float = 3f): PrintAttributes {
        val m = if (whole) paper.margin else 0f
        val size = when {
            paper.height == 297f && paper.width == 210f -> PrintAttributes.MediaSize.ISO_A4.let { if (paper.landscape) it.asLandscape() else it }
            else -> PrintAttributes.MediaSize("mivo", "Mivo", mils(paper.width - if (whole) 0f else 2 * paper.margin),
                mils(if (whole && !paper.receipt) paper.height ?: (tall + 2 * m + spare) else tall + 2 * m + spare))
        }
        return PrintAttributes.Builder().setMediaSize(size).setMinMargins(mils(m).let { PrintAttributes.Margins(it, it, it, it) })
            .setResolution(if (m > 0) POINTS else PrintAttributes.Resolution("mivo", "Mivo", 600, 600)).setColorMode(PrintAttributes.COLOR_MODE_COLOR).build()
    }

    private fun system() {
        val pm = a.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (pm == null) { send(); return }
        val job = pm.print(name, Edges(web.createPrintDocumentAdapter(name), mils(paper.margin)), how(true))
        // the web view stays until Android has read it
        fun wait(left: Int) { web.postDelayed({ if (left == 0 || job.isCompleted || job.isCancelled || job.isFailed) finish() else wait(left - 1) }, 3000) }
        wait(100)
    }

    private fun pdf(whole: Boolean, then: (File?) -> Unit) {
        var over = false
        val done = { f: File? -> if (!over) { over = true; then(f) } }
        web.postDelayed({ done(null) }, 25000) // a web view that never answers must not leave the person waiting
        val to = File(File(a.cacheDir, "files").apply { mkdirs() }, name + (if (whole) "" else " (80)") + ".pdf")
        fun make(spare: Float, again: Boolean) {
            try {
                PdfFile.write(web.createPrintDocumentAdapter(name), how(whole, spare), to) { f ->
                    if (f != null && again && paper.receipt && pages(f) > 1) make(spare + tall * .15f + 10f, false) else done(f)
                }
            } catch (_: Throwable) { done(null) }
        }
        make(3f, true)
    }

    private fun pages(f: File) = runCatching {
        android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY)).use { it.pageCount }
    }.getOrDefault(1)

    private fun send() = pdf(true) { f ->
        if (f != null) { a.share(f, "application/pdf"); finish() }
        else if (a.getSystemService(Context.PRINT_SERVICE) != null) system()
        else { a.say(Words.t("file.bad")); finish() }
    }

    private fun receipt(p: ReceiptPrinter) {
        a.say(Words.t("rp.sending"))
        pdf(false) { f ->
            if (f == null) { a.say(Words.t("rp.fail")); finish(); return@pdf }
            Thread {
                val ok = runCatching { p.send(a, EscPos.from(f, paper.dots)) }.isSuccess
                f.delete()
                a.runOnUiThread { if (ok) { a.say(Words.t("rp.sent")); finish() } else failed(p) }
            }.start()
        }
    }

    private fun failed(p: ReceiptPrinter) {
        val c = Ui.themed(a, a.dark)
        val col = Ui.column(c, 10)
        var taken = false
        fun go(what: () -> Unit) { taken = true; sheet?.dismiss(); what() }
        col.addView(Ui.title(c, p.name))
        col.addView(Ui.body(c, Words.t("rp.fail")).apply { setPadding(0, 0, 0, Ui.dp(c, 8)) })
        col.addView(Ui.button(c, Words.t("off.retry"), R.drawable.ic_receipt, main = true) { go { receipt(p) } })
        col.addView(Ui.button(c, Words.t("rp.change"), R.drawable.ic_settings) { go { setUp(true) } })
        col.addView(Ui.button(c, Words.t("pdf"), R.drawable.ic_pdf) { go { send() } })
        sheet = Ui.sheet(c, col).apply { setOnDismissListener { if (!taken) finish() }; show() }
    }

    private fun finish() {
        if (current === this) current = null
        web.post { (web.parent as? ViewGroup)?.removeView(web); web.destroy() }
    }

    /** Android's print screen asks only for the margins that the chosen printer can't do without, and for a PDF that is none: the paper keeps its own */
    private class Edges(private val of: PrintDocumentAdapter, private val m: Int) : PrintDocumentAdapter() {
        private fun kept(a: PrintAttributes): PrintAttributes {
            val n = a.minMargins ?: PrintAttributes.Margins.NO_MARGINS
            return PrintAttributes.Builder().apply {
                a.mediaSize?.let(::setMediaSize); setResolution(POINTS)
                if (a.colorMode != 0) setColorMode(a.colorMode)
                if (a.duplexMode != 0) setDuplexMode(a.duplexMode)
                setMinMargins(PrintAttributes.Margins(maxOf(n.leftMils, m), maxOf(n.topMils, m), maxOf(n.rightMils, m), maxOf(n.bottomMils, m)))
            }.build()
        }
        override fun onStart() = of.onStart()
        override fun onLayout(old: PrintAttributes?, new: PrintAttributes, stop: CancellationSignal?, back: LayoutResultCallback, extras: Bundle?) = of.onLayout(old?.let(::kept), kept(new), stop, back, extras)
        override fun onWrite(pages: Array<out PageRange>, to: ParcelFileDescriptor, stop: CancellationSignal?, back: WriteResultCallback) = of.onWrite(pages, to, stop, back)
        override fun onFinish() = of.onFinish()
    }

    companion object {
        /** the web view counts margins in dots and then reads them as points (1/72 inch), so they come right only where the two are one.
            Letters are drawn as shapes either way: the paper is as sharp as the printer */
        private val POINTS = PrintAttributes.Resolution("mivo72", "Mivo", 72, 72)
        private var current: PrintJob? = null
        fun start(a: MainActivity, html: String, title: String, page: String) {
            if (html.isEmpty()) return
            current?.let { it.sheet?.setOnDismissListener(null); it.sheet?.dismiss(); it.finish() }
            current = PrintJob(a, html, title, page)
        }
        /** the lock covers the app: nothing of a paper stays in front of it */
        fun hide() { current?.sheet?.dismiss() }
    }
}
