package com.mivoo.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.PreviewView
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import java.util.concurrent.Executors
import zxingcpp.BarcodeReader

/**
 * Reads barcodes with the camera and types them into the box the page asked from. At the cashier it stays open and
 * shows what each code added, so a basket is scanned item after item. The picture never leaves the phone and is not kept.
 */
@SuppressLint("ViewConstructor")
class Scanner(private val a: MainActivity, private val many: Boolean, private val found: (String) -> Unit, private val closed: () -> Unit) : FrameLayout(a) {
    private val view = PreviewView(a).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
    private val glass = Glass(a)
    private val worker = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private val bar = FrameLayout(a)
    private val hint = TextView(a)
    private val light = ImageButton(a)
    private var last = "" to 0L
    private var over = false
    private val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }.getOrNull()

    init {
        setBackgroundColor(Color.BLACK)
        isClickable = true
        Ui.direction(this)
        addView(view)
        addView(glass)
        hint.apply {
            text = Words.t("scan.hint"); setTextColor(Color.WHITE); textSize = 17f; typeface = Ui.font(a); gravity = Gravity.CENTER; maxLines = 2
            setPadding(dp(18), dp(10), dp(18), dp(10)); background = pill(0x99000000.toInt())
            ViewCompat.setAccessibilityLiveRegion(this, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
        }
        light.apply {
            setImageResource(R.drawable.ic_light); setColorFilter(Color.WHITE); background = pill(0x66000000)
            contentDescription = Words.t("scan.light"); visibility = GONE
        }
        val close = Ui.button(a, Words.t(if (many) "done" else "cancel"), main = true) { close() }
        close.id = R.id.scanner_close
        val low = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; Ui.direction(this)
            addView(hint, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(20), 0, dp(20), dp(24)) })
            addView(close, LinearLayout.LayoutParams(dp(180), dp(56)))
        }
        bar.addView(low, LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(24) })
        bar.addView(light, LayoutParams(dp(52), dp(52), Gravity.TOP or Gravity.END).apply { setMargins(dp(12), dp(10), dp(12), 0) })
        addView(bar)
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, w ->
            val i = w.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            bar.updatePadding(i.left, i.top, i.right, i.bottom); w
        }
        a.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        when {
            !a.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) -> stop("scan.none", false)
            else -> a.allow(Manifest.permission.CAMERA) { ok -> if (over) return@allow; if (ok) start() else stop("scan.denied", true) }
        }
    }

    private fun dp(v: Int) = Ui.dp(context, v)
    private fun pill(c: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(26).toFloat() }

    private fun stop(key: String, settings: Boolean) {
        glass.visibility = GONE; hint.visibility = GONE
        val col = Ui.column(context, 18).apply { gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(TextView(context).apply { text = Words.t(key); setTextColor(Color.WHITE); textSize = 17f; typeface = Ui.font(context); gravity = Gravity.CENTER })
        if (settings) col.addView(Ui.button(context, Words.t("settings"), main = true) {
            a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.packageName, null)))
        }.apply { layoutParams = LinearLayout.LayoutParams(dp(220), dp(54)) })
        addView(col, LayoutParams(-1, -2, Gravity.CENTER).apply { setMargins(dp(28), 0, dp(28), 0) })
    }

    private fun start() {
        val f = ProcessCameraProvider.getInstance(a)
        f.addListener({
            if (over) return@addListener
            runCatching { bind(f.get()) }.onFailure { stop("scan.none", false) }
        }, ContextCompat.getMainExecutor(a))
    }

    private fun bind(p: ProcessCameraProvider) {
        provider = p
        val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
        val size = ResolutionSelector.Builder().setResolutionStrategy(
            ResolutionStrategy(android.util.Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build()
        val read = ImageAnalysis.Builder().setResolutionSelector(size).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        val reader = Codes.reader()
        read.setAnalyzer(worker) { img ->
            img.use {
                val code = runCatching { Codes.first(reader.read(it)) }.getOrNull()
                if (code != null) post { seen(code) }
            }
        }
        val back = if (p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
        // what is read is what is seen: both use the same part of the picture
        val port = view.viewPort
        val group = UseCaseGroup.Builder().addUseCase(preview).addUseCase(read).apply { if (port != null) setViewPort(port) }.build()
        val cam = p.bindToLifecycle(a, back, group)
        if (cam.cameraInfo.hasFlashUnit()) {
            light.visibility = VISIBLE
            light.setOnClickListener {
                val on = cam.cameraInfo.torchState.value != TorchState.ON
                cam.cameraControl.enableTorch(on)
                light.background = pill(if (on) context.getColor(R.color.brand) else 0x66000000)
            }
        }
    }

    private fun seen(code: String) {
        if (over) return
        val t = SystemClock.elapsedRealtime()
        if (code == last.first && t - last.second < 1600) { last = code to t; return }
        last = code to t
        if (many) found(code) else { felt(true); close(); found(code) }
    }

    /** the page's answer: what the code added, or that no item has it */
    fun got(ok: Boolean, text: String) {
        felt(ok)
        hint.text = text
        val c = context.getColor(if (ok) R.color.brand else R.color.bad)
        hint.background = pill(c)
        glass.colour(c)
        glass.removeCallbacks(calm); glass.postDelayed(calm, 900)
    }
    private val calm = Runnable { glass.colour(Color.WHITE) }

    @Suppress("DEPRECATION")
    private fun felt(ok: Boolean) {
        tone?.startTone(if (ok) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_NACK, if (ok) 90 else 220)
        val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (Build.VERSION.SDK_INT >= 26) v.vibrate(if (ok) VibrationEffect.createOneShot(35, 180) else VibrationEffect.createWaveform(longArrayOf(0, 60, 70, 60), -1))
        else v.vibrate(if (ok) 35 else 160)
    }

    fun close() {
        if (over) return
        over = true
        a.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        provider?.unbindAll()
        worker.shutdown()
        postDelayed({ tone?.release() }, 400)
        closed()
    }

    /** the dark around the frame, and its four corners */
    private class Glass(c: Context) : View(c) {
        private val dim = Paint().apply { color = 0x8C000000.toInt() }
        private val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = Ui.dp(c, 4).toFloat(); strokeCap = Paint.Cap.ROUND; color = Color.WHITE }
        private val path = Path()
        private val box = RectF()
        private val r = Ui.dp(c, 24).toFloat()
        init { setLayerType(LAYER_TYPE_HARDWARE, null) }
        fun colour(c: Int) { line.color = c; invalidate() }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            val bw = minOf(w - Ui.dp(context, 56), Ui.dp(context, 420)).toFloat(); val bh = minOf(bw * .62f, h * .4f)
            box.set((w - bw) / 2, (h - bh) / 2 - Ui.dp(context, 40), (w + bw) / 2, (h + bh) / 2 - Ui.dp(context, 40))
            val arm = Ui.dp(context, 28).toFloat()
            path.reset()
            for ((x, y, d) in listOf(Triple(box.left, box.top, 1f to 1f), Triple(box.right, box.top, -1f to 1f), Triple(box.right, box.bottom, -1f to -1f), Triple(box.left, box.bottom, 1f to -1f))) {
                path.moveTo(x, y + d.second * (r + arm)); path.lineTo(x, y + d.second * r)
                path.quadTo(x, y, x + d.first * r, y); path.lineTo(x + d.first * (r + arm), y)
            }
        }
        override fun onDraw(c: Canvas) {
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dim)
            c.drawRoundRect(box, r, r, hole)
            c.drawPath(path, line)
        }
    }
}

object Codes {
    private val kinds = setOf(BarcodeReader.Format.EAN_13, BarcodeReader.Format.EAN_8, BarcodeReader.Format.UPC_A, BarcodeReader.Format.UPC_E,
        BarcodeReader.Format.CODE_128, BarcodeReader.Format.CODE_39, BarcodeReader.Format.CODE_93, BarcodeReader.Format.ITF,
        BarcodeReader.Format.QR_CODE, BarcodeReader.Format.DATA_MATRIX)

    fun reader() = BarcodeReader(BarcodeReader.Options(formats = kinds, tryHarder = true, tryRotate = true, tryInvert = false))

    fun first(found: List<BarcodeReader.Result>): String? = found.mapNotNull { it.text?.trim() }.firstOrNull { it.isNotEmpty() && it.length <= 80 }
}
