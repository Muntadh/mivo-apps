package com.mivoo.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.Animatable
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.animation.PathInterpolator
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * The opening: the logo alone on the plain ground, one ribbon that draws itself from the foot of the M outward, blue, then goes on as
 * the two dark strands. The owner chose this motion on Dec 25, 2026, and the iPhone app has the same (ios/Mivo/LaunchMark.swift).
 * It never makes the opening wait: the moment the page is drawn it lets go, or flies to the page's own logo when the page has one
 * (window.__mvMark, public/side.js in Mivo-web). Someone who turned the phone's motion off sees the logo stand still.
 */
@SuppressLint("ViewConstructor")
class LaunchMark(private val a: MainActivity) : FrameLayout(a) {
    private val still = Settings.Global.getFloat(a.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f || (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())
    private val moving = ImageView(a)
    private val logo = Logo(a)
    private var startedAt = 0L
    private var leaving = false
    /** true from the start until the page has taken over */
    val there get() = parent != null
    val moves get() = !still

    init {
        setBackgroundColor(a.getColor(R.color.ground))
        isClickable = true // nothing behind it can be pressed yet
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        clipChildren = false
        val w = Ui.dp(a, 168); val h = (w * Logo.H / Logo.W).toInt()
        addView(moving, LayoutParams(w, h, Gravity.CENTER)); addView(logo, LayoutParams(w, h, Gravity.CENTER))
        logo.visibility = if (still) VISIBLE else INVISIBLE
    }

    /** the phone's own opening picture has gone: the ribbon leaves the foot of the M. Its frames belong to the phone's drawing thread, not to the app's */
    fun begin() {
        if (startedAt != 0L) return
        startedAt = SystemClock.elapsedRealtime()
        if (still) return
        moving.setImageDrawable(ContextCompat.getDrawable(a, R.drawable.launch_mark))
        (moving.drawable as? Animatable)?.start()
    }

    /** calls back when the logo's first frame has reached the screen, or after 150 ms */
    fun onGlass(then: () -> Unit) {
        var done = false
        val once = { if (!done) { done = true; then() } }
        if (Build.VERSION.SDK_INT >= 29 && isAttachedToWindow) viewTreeObserver.registerFrameCommitCallback { post(once) }
        postDelayed(once, 150); invalidate()
    }

    /** the page is drawn: no logo of its own on it, or no motion wanted */
    fun leave(web: WebView?) {
        if (!there || leaving) return
        leaving = true
        val out = { animate().alpha(0f).setDuration(250).withEndAction(::gone); Unit }
        if (web == null) gone() else drawn(web, out)
    }

    /** the page has the same logo on its first screen: ours goes to that place while the page comes in around it, so there is one logo on the way */
    fun land(web: WebView, at: JSONObject) {
        if (!there || leaving) { here(web); return }
        if (still || startedAt == 0L) { here(web); leave(web); return }
        leaving = true
        isClickable = false // the page can be used from the first moment
        drawn(web) {
            // the place is asked again: the one said with «ready» can be a little old
            web.evaluateJavascript("(function(){var q=window.__mvMarkAt?window.__mvMarkAt():null;return q&&q.concat(innerWidth)})()") { r ->
                val q = runCatching { JSONArray(r).let { j -> FloatArray(5) { i -> j.getDouble(i).toFloat() } } }.getOrNull()
                val one = if (q != null && q[4] > 0) web.width / q[4] else resources.displayMetrics.density // one of the page's pixels
                val p = q ?: floatArrayOf(at.optDouble("x").toFloat(), at.optDouble("y").toFloat(), at.optDouble("w").toFloat(), at.optDouble("h").toFloat())
                val w0 = IntArray(2).also(web::getLocationInWindow); val s0 = IntArray(2).also(::getLocationInWindow)
                fly(web, p[0] * one + w0[0] - s0[0], p[1] * one + w0[1] - s0[1], p[2] * one, p[3] * one, at)
            }
        }
    }

    private fun fly(web: WebView, x: Float, y: Float, w: Float, h: Float, m: JSONObject) {
        val ok = w > Ui.dp(a, 20) && h > Ui.dp(a, 15) && x >= 0 && y >= 0 && x + w <= width && y + h <= height && logo.width > 0
        if (!ok) { here(web); animate().alpha(0f).setDuration(250).withEndAction(::gone); return }
        // a page that was there at once: the ribbon finishes drawing itself on the way
        logo.since(startedAt)
        logo.visibility = VISIBLE; moving.visibility = INVISIBLE
        logo.recolour(rgb(m.optJSONArray("p")), rgb(m.optJSONArray("c")), 420)
        ValueAnimator.ofInt(255, 0).apply {
            startDelay = 100; duration = 280; interpolator = PathInterpolator(0f, 0f, .58f, 1f)
            val c = a.getColor(R.color.ground)
            addUpdateListener { setBackgroundColor(Color.argb(it.animatedValue as Int, Color.red(c), Color.green(c), Color.blue(c))) }
            start()
        }
        val k = w / logo.width
        logo.animate().translationX(x + w / 2 - (logo.left + logo.width / 2f)).translationY(y + h / 2 - (logo.top + logo.height / 2f)).scaleX(k).scaleY(k)
            .setDuration(420).setInterpolator(PathInterpolator(.45f, 0f, .2f, 1f)).withEndAction {
                val rest = startedAt + Logo.TIME - SystemClock.elapsedRealtime()
                postDelayed({ here(web); drawn(web) { postDelayed(::gone, 60) } }, rest.coerceAtLeast(0))
            }
    }

    /** the page's own logo shows itself */
    private fun here(web: WebView) = web.evaluateJavascript("window.__mvMarkHere&&window.__mvMarkHere()", null)

    /** calls back once what the page has drawn is really on the glass: «ready» can come a moment before that. A page that says nothing is not waited for */
    private fun drawn(web: WebView, then: () -> Unit) {
        var done = false
        val once = { if (!done) { done = true; then() } }
        web.postVisualStateCallback(1, object : WebView.VisualStateCallback() { override fun onComplete(id: Long) { web.postOnAnimation { web.postOnAnimation(once) } } })
        postDelayed(once, 700)
    }

    fun gone() { (parent as? android.view.ViewGroup)?.removeView(this) }

    private fun rgb(c: JSONArray?) = c?.takeIf { it.length() == 3 }?.let { Color.rgb(it.optInt(0), it.optInt(1), it.optInt(2)) }

    /** the logo as lines, clean at any size, whole or as far as the ribbon has come */
    private class Logo(c: Context) : View(c) {
        companion object {
            const val W = 116.4f; const val H = 88.6f; const val TIME = 860L
            private const val STROKE = 12.5f; private const val SPACE = 15.9f
        }
        private val front = Path().apply {
            moveTo(33.626f, 75.770f); lineTo(33.619f, 75.778f); quadTo(18f, 94f, 18f, 70f); lineTo(18f, 41f); quadTo(18f, 22f, 29.124f, 37.403f); lineTo(64.731f, 86.704f)
            quadTo(70f, 94f, 75.269f, 86.704f); lineTo(110.876f, 37.403f); quadTo(122f, 22f, 122f, 41f); lineTo(122f, 70f); quadTo(122f, 94f, 106.381f, 75.778f); lineTo(106.374f, 75.770f)
        }
        private val over = Path().apply { moveTo(33.626f, 75.770f); lineTo(76.984f, 25.185f); quadTo(90f, 10f, 100.858f, 26.796f); lineTo(109.2f, 39.7f) }
        private val under = Path(over).apply { transform(Matrix().apply { setScale(-1f, 1f, 70f, 0f) }) }
        private val long = android.graphics.PathMeasure(front, false).length; private val short = android.graphics.PathMeasure(over, false).length
        private val ease = PathInterpolator(.5f, .02f, .18f, 1f)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeWidth = STROKE }
        private val cut = Paint(line).apply { strokeWidth = SPACE; xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        private var ribbon = c.getColor(R.color.brand); private var strands = c.getColor(R.color.strand)
        private var began = 0L

        fun since(t: Long) { began = t; invalidate() }

        /** the page may be light on a phone that is dark: on its way the logo takes the colours of the page's own */
        fun recolour(b: Int?, k: Int?, time: Long) {
            val mix = ArgbEvaluator(); val b0 = ribbon; val k0 = strands
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = time
                addUpdateListener { val f = it.animatedValue as Float; b?.let { ribbon = mix.evaluate(f, b0, it) as Int }; k?.let { strands = mix.evaluate(f, k0, it) as Int }; invalidate() }
                addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(x: Animator) { b?.let { ribbon = it }; k?.let { strands = it }; invalidate() } })
                start()
            }
        }

        private fun part(p: Path, from: Float, to: Float) = Path().also { android.graphics.PathMeasure(p, false).getSegment(from, to, it, true) }

        override fun onDraw(c: Canvas) {
            val t = if (began == 0L) 1f else ((SystemClock.elapsedRealtime() - began) / TIME.toFloat()).coerceIn(0f, 1f)
            var f = front; var o = over; var u = under
            if (t < 1f) {
                val d = ease.getInterpolation(t) * (long / 2 + short); val x = minOf(d, long / 2); val y = maxOf(0f, d - long / 2)
                f = part(front, long / 2 - x, long / 2 + x); o = part(over, 0f, y); u = part(under, 0f, y)
                postInvalidateOnAnimation()
            }
            val s = width / W
            c.save(); c.scale(s, s); c.translate(-11.8f, -11.7f)
            // a strand passes under another: a thin space stays on each side of the one above it, and what is behind the logo shows through
            val all = c.saveLayer(0f, 0f, 140f, 108f, null)
            line.color = strands
            c.drawPath(u, line); c.drawPath(o, cut); c.drawPath(o, line); c.drawPath(f, cut)
            line.color = ribbon
            c.drawPath(f, line)
            c.restoreToCount(all); c.restore()
        }
    }
}
