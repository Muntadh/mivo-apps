package com.mivoo.app

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.content.edit

/**
 * The optional lock: a finger, a face or the phone's own code opens the app after it was closed or left for half a minute.
 * Off until the person turns it on from the account menu. While it is on, the list of recent apps does not show the books.
 */
class AppLock(private val a: MainActivity) {
    private val kept = a.getSharedPreferences("mivo", Context.MODE_PRIVATE)
    private val how = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    private var leftAt = 0L
    private var locked = false
    private var asking = false
    val cover: View

    var on: Boolean
        get() = kept.getBoolean("lock", false)
        private set(v) { kept.edit { putBoolean("lock", v) }; hideFromRecents() }

    /** null when the phone has no finger, face or code at all */
    val kind: String? get() = if (BiometricManager.from(a).canAuthenticate(how) == BiometricManager.BIOMETRIC_SUCCESS) "touch" else null

    init {
        val c = Ui.themed(a, a.dark)
        val col = Ui.column(c, 16).apply { gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(Ui.title(c, Words.t("lock.title")).apply { gravity = Gravity.CENTER })
        col.addView(Ui.button(c, Words.t("lock.why"), main = true) { tryOpen() }.apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(c, 220), Ui.dp(c, 54))
        })
        cover = FrameLayout(c).apply {
            setBackgroundColor(c.getColor(R.color.ground))
            isClickable = true
            visibility = View.GONE
            addView(ImageView(c).apply { setImageResource(R.drawable.logo) }, FrameLayout.LayoutParams(Ui.dp(c, 288), Ui.dp(c, 288), Gravity.CENTER))
            addView(col, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = Ui.dp(c, 72) })
        }
        hideFromRecents()
    }

    private fun hideFromRecents() { if (Build.VERSION.SDK_INT >= 33) a.setRecentsScreenshotEnabled(!on) }

    /** turning it on or off both need the owner of the phone */
    fun change(to: Boolean, done: () -> Unit) = ask { ok -> if (ok) on = to; done() }

    fun left() { leftAt = SystemClock.elapsedRealtime() }

    fun back(launching: Boolean) {
        if (!on || kind == null) { locked = false; cover.visibility = View.GONE; return }
        if (launching || (!asking && SystemClock.elapsedRealtime() - leftAt > 30_000)) locked = true
        if (locked) { cover.visibility = View.VISIBLE; cover.bringToFront(); tryOpen() }
    }

    private fun tryOpen() {
        if (!locked || asking) return
        ask { ok -> if (ok) { locked = false; cover.visibility = View.GONE } }
    }

    private fun ask(done: (Boolean) -> Unit) {
        if (asking) return
        asking = true
        val p = BiometricPrompt(a, ContextCompat.getMainExecutor(a), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { asking = false; leftAt = SystemClock.elapsedRealtime(); done(true) }
            override fun onAuthenticationError(code: Int, s: CharSequence) { asking = false; done(false) }
        })
        p.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(Words.t("lock.why")).setAllowedAuthenticators(how).setConfirmationRequired(false).build())
    }
}
