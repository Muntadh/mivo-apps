package com.mivoo.app

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.createBitmap
import androidx.core.view.ViewCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.radiobutton.MaterialRadioButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.io.ByteArrayOutputStream

/** Where the shop's receipt printer is: its address on the network, or one of the printers paired by Bluetooth. */
@SuppressLint("MissingPermission", "SetTextI18n")
class PrinterSetup(private val a: MainActivity, private val done: (ReceiptPrinter?) -> Unit) {
    private val c = Ui.themed(a, a.dark)
    private val was = ReceiptPrinter.kept(a)
    private var kind = was?.kind ?: "net"
    private var picked: Pair<String, String>? = was?.takeIf { it.kind == "bt" }?.let { it.address to it.name }
    private val net = Ui.column(c, 10)
    private val bt = Ui.column(c, 10)
    private val box = TextInputLayout(c, null, com.google.android.material.R.attr.textInputOutlinedStyle)
    private val ip = TextInputEditText(box.context)
    private val direct = MaterialSwitch(c)
    private var result: ReceiptPrinter? = null
    private lateinit var sheet: BottomSheetDialog
    private val note = Ui.body(c, "").apply { visibility = View.GONE; ViewCompat.setAccessibilityLiveRegion(this, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE) }

    fun show() {
        val col = Ui.column(c, 14)
        col.addView(Ui.title(c, Words.t("rp.printer")))
        col.addView(Ui.body(c, Words.t("rp.intro")))
        col.addView(tabs())
        drawNet(); drawBt()
        col.addView(net); col.addView(bt)
        direct.apply { text = Words.t("rp.direct"); textSize = 16f; isChecked = was?.direct ?: true; minHeight = Ui.dp(c, 48); setTextColor(c.getColor(R.color.ink)) }
        col.addView(direct, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        col.addView(note, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        col.addView(Ui.button(c, Words.t("rp.save"), main = true) { chosen()?.let { it.keep(a); result = it; sheet.dismiss() } }.apply { id = R.id.printer_save })
        col.addView(Ui.button(c, Words.t("rp.test"), R.drawable.ic_receipt) { chosen()?.let(::test) }.apply { id = R.id.printer_test })
        pick(kind)
        val scroll = androidx.core.widget.NestedScrollView(c).apply { addView(col) }
        sheet = Ui.sheet(c, scroll).apply { setOnDismissListener { done(result) }; show() }
    }

    private fun tabs() = MaterialButtonToggleGroup(c).apply {
        isSingleSelection = true; isSelectionRequired = true; Ui.direction(this)
        for ((k, w) in listOf("net" to "rp.net", "bt" to "rp.bt")) addView(MaterialButton(c, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            id = View.generateViewId(); tag = k; text = Words.t(w); isAllCaps = false; letterSpacing = 0f; textSize = 15f; minHeight = Ui.dp(c, 50)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        for (i in 0 until childCount) if (getChildAt(i).tag == kind) check(getChildAt(i).id)
        addOnButtonCheckedListener { g, id, on -> if (on) pick(g.findViewById<View>(id).tag as String) }
    }

    private fun pick(k: String) {
        kind = k
        net.visibility = if (k == "net") View.VISIBLE else View.GONE
        bt.visibility = if (k == "bt") View.VISIBLE else View.GONE
    }

    private fun drawNet() {
        box.hint = Words.t("rp.ip"); box.helperText = Words.t("rp.ipHint")
        ip.id = R.id.printer_ip
        ip.inputType = InputType.TYPE_CLASS_PHONE; ip.textDirection = View.TEXT_DIRECTION_LTR; ip.setText(was?.takeIf { it.kind == "net" }?.address ?: "")
        box.addView(ip, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        net.addView(box, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val hits = RadioGroup(c).apply { Ui.direction(this) }
        val look = MaterialButton(c, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply { text = Words.t("rp.find"); isAllCaps = false; letterSpacing = 0f; textSize = 15f; minHeight = Ui.dp(c, 48) }
        look.setOnClickListener {
            look.isEnabled = false; look.text = Words.t("rp.finding"); hits.removeAllViews()
            Thread {
                val all = runCatching { ReceiptPrinter.find() }.getOrDefault(emptyList())
                a.runOnUiThread {
                    look.isEnabled = true; look.text = Words.t("rp.find")
                    if (all.isEmpty()) tell(Words.t("rp.notFound"))
                    if (all.size == 1) ip.setText(all[0]) else all.forEach { x -> hits.addView(row(x) { ip.setText(x) }) }
                }
            }.start()
        }
        net.addView(look, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        net.addView(hits)
    }

    private fun row(s: String, press: () -> Unit): RadioButton = MaterialRadioButton(c).apply {
        id = View.generateViewId(); text = s; textSize = 16f; typeface = Ui.font(c); minHeight = Ui.dp(c, 48); setTextColor(c.getColor(R.color.ink)); setOnClickListener { press() }
        layoutParams = RadioGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    private fun drawBt() {
        bt.removeAllViews()
        if (Build.VERSION.SDK_INT >= 31 && !a.has(Manifest.permission.BLUETOOTH_CONNECT)) {
            bt.addView(Ui.button(c, Words.t("rp.btAsk")) { a.allow(Manifest.permission.BLUETOOTH_CONNECT) { drawBt() } })
            return
        }
        val all = runCatching { (a.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.bondedDevices }.getOrNull().orEmpty()
            .filter { d -> d.bluetoothClass?.majorDeviceClass.let { it == 0x600 || it == 0x1F00 || it == null } } // printers, and those that don't say what they are
        val g = RadioGroup(c).apply { Ui.direction(this) }
        for (d in all) g.addView(row(d.name ?: d.address) { picked = d.address to (d.name ?: d.address) }.also { it.isChecked = picked?.first == d.address })
        bt.addView(g)
        if (all.isEmpty()) bt.addView(Ui.body(c, Words.t("rp.pair")))
        bt.addView(MaterialButton(c, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            text = Words.t("rp.pairGo"); typeface = Ui.font(c, true); isAllCaps = false; letterSpacing = 0f; textSize = 15f; minHeight = Ui.dp(c, 48)
            setOnClickListener { a.whenBack = { drawBt() }; runCatching { a.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
    }

    private fun chosen(): ReceiptPrinter? {
        box.error = null
        if (kind == "net") {
            val x = ReceiptPrinter.clean(ip.text.toString())
            if (!ReceiptPrinter.good(x)) { box.error = Words.t("rp.pick"); return null }
            return ReceiptPrinter("net", x, x, direct.isChecked)
        }
        val p = picked ?: run { tell(Words.t("rp.pick")); return null }
        return ReceiptPrinter("bt", p.first, p.second, direct.isChecked)
    }

    /** said inside the sheet: a message at the foot of the screen would lie behind it */
    private fun tell(s: String) { note.text = s; note.visibility = View.VISIBLE }

    private fun test(p: ReceiptPrinter) {
        tell(Words.t("rp.sending"))
        Thread {
            val out = ByteArrayOutputStream().apply { write(byteArrayOf(0x1B, 0x40)) }
            EscPos.picture(page(), out)
            out.write(byteArrayOf(0x1B, 0x64, 4, 0x1D, 0x56, 0x42, 0))
            val ok = runCatching { p.send(a, out.toByteArray()) }.isSuccess
            a.runOnUiThread { tell(Words.t(if (ok) "rp.sent" else "rp.fail")) }
        }.start()
    }

    /** the logo and one line, 48 mm wide so that both papers take it */
    private fun page(): Bitmap {
        val b = createBitmap(384, 330)
        val k = Canvas(b); k.drawColor(Color.WHITE)
        val day = Ui.themed(a, false)
        AppCompatResources.getDrawable(day, R.drawable.logo)?.apply { setBounds(-8, -76, 392, 324); draw(k) }
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 26f; textAlign = Paint.Align.CENTER; typeface = Ui.font(c, true); color = Color.BLACK }
        k.drawText(Words.t("rp.testLine"), 192f, 270f, t)
        k.drawText("www.mivoo.cloud", 192f, 310f, t.apply { typeface = Ui.font(c); textSize = 22f })
        return b
    }
}
