package com.mivoo.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputLayout

/** Small pieces shared by the app's own sheets, so they look like one hand made them. */
object Ui {
    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density + .5f).toInt()

    /** the app's own sheets follow the page's day or night and its language, not the phone's */
    fun themed(a: Activity, dark: Boolean): Context {
        val conf = Configuration(a.resources.configuration)
        conf.uiMode = (conf.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        conf.setLayoutDirection(java.util.Locale(if (Words.rightToLeft) "ar" else "en"))
        return ContextThemeWrapper(a, R.style.Theme_Mivo).apply { applyOverrideConfiguration(conf) }
    }

    fun direction(v: View) { v.layoutDirection = if (Words.rightToLeft) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR }

    /** the words start on the side of the app's language, whatever the phone's is and whatever letter they begin with */
    private fun side() = if (Words.rightToLeft) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR

    fun column(c: Context, gap: Int = 0) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        direction(this)
        if (gap > 0) { showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE; dividerDrawable = Space(dp(c, gap)) }
    }

    /** IBM Plex Sans Arabic, as on Mivo's own pages: one file holds the Arabic, Kurdish and Latin letters */
    fun font(c: Context, bold: Boolean = false): Typeface = runCatching { ResourcesCompat.getFont(c, if (bold) R.font.plex_bold else R.font.plex) }.getOrNull()
        ?: if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT

    /** the same letters for everything inside v that Material drew with the phone's own */
    fun letters(v: View?) {
        if (v is TextInputLayout) v.typeface = font(v.context)
        if (v is TextView) { if (v.tag != BOLD) v.typeface = font(v.context, v is android.widget.Button && v !is CompoundButton) }
        if (v is ViewGroup) for (i in 0 until v.childCount) letters(v.getChildAt(i))
    }
    private const val BOLD = "bold"

    fun title(c: Context, s: String) = TextView(c).apply {
        text = s; textSize = 20f; typeface = font(c, true); tag = BOLD
        setTextColor(c.getColor(R.color.ink)); textDirection = side()
        ViewCompat.setAccessibilityHeading(this, true)
    }

    fun body(c: Context, s: String) = TextView(c).apply {
        text = s; textSize = 15f; setLineSpacing(0f, 1.15f); setTextColor(c.getColor(R.color.ink_soft)); textDirection = side(); typeface = font(c)
    }

    fun button(c: Context, s: String, @DrawableRes icon: Int = 0, main: Boolean = false, press: () -> Unit) = MaterialButton(c).apply {
        text = s; textSize = 16f; isAllCaps = false; letterSpacing = 0f; typeface = font(c, true)
        minHeight = dp(c, 54); insetTop = 0; insetBottom = 0; cornerRadius = dp(c, 27)
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        if (icon != 0) { setIconResource(icon); iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START; iconPadding = dp(c, 10); iconSize = dp(c, 22) }
        val back = c.getColor(if (main) R.color.brand else R.color.brand_soft)
        val fore = if (main) 0xFFFFFFFF.toInt() else c.getColor(R.color.ink)
        backgroundTintList = ColorStateList.valueOf(back); setTextColor(fore); iconTint = ColorStateList.valueOf(if (main) fore else c.getColor(R.color.brand))
        setOnClickListener { press() }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun sheet(c: Context, content: View): BottomSheetDialog = BottomSheetDialog(c).apply {
        val pad = dp(c, 22)
        val frame = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; direction(this)
            setPadding(pad, dp(c, 24), pad, dp(c, 24))
            addView(content, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        letters(content)
        setContentView(frame)
        behavior.skipCollapsed = true
        behavior.state = BottomSheetBehavior.STATE_EXPANDED
    }

    private class Space(private val h: Int) : android.graphics.drawable.ColorDrawable(0) { override fun getIntrinsicHeight() = h }
}
