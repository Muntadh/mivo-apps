package com.mivoo.app

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** A receipt printer (ESC/POS, which the 80 and 58 mm printers in the shops speak), on the network or paired by Bluetooth. */
data class ReceiptPrinter(val kind: String, val address: String, val name: String, val direct: Boolean) {
    fun keep(c: Context) = c.getSharedPreferences("mivo", Context.MODE_PRIVATE).edit {
        putString("rp.kind", kind); putString("rp.address", address); putString("rp.name", name); putBoolean("rp.direct", direct)
    }

    /** off the main thread; throws when the printer can't be reached */
    @SuppressLint("MissingPermission")
    fun send(c: Context, bytes: ByteArray) {
        if (kind == "net") {
            val (host, port) = split(address)
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), 4000)
                s.soTimeout = 1200
                s.getOutputStream().apply { write(bytes); flush() }
                s.shutdownOutput()
                runCatching { s.getInputStream().read() } // the printer closes when it has taken it all
            }
        } else {
            val a = (c.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter ?: error("no bluetooth")
            a.getRemoteDevice(address).createRfcommSocketToServiceRecord(SPP).use { s ->
                s.connect()
                slowly(s.outputStream, bytes)
                Thread.sleep(1200)
            }
        }
    }

    /** small Bluetooth printers lose what arrives faster than they print */
    private fun slowly(o: OutputStream, b: ByteArray) {
        var i = 0
        while (i < b.size) { val n = minOf(1024, b.size - i); o.write(b, i, n); o.flush(); i += n; Thread.sleep(12) }
    }

    companion object {
        private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        fun kept(c: Context): ReceiptPrinter? = c.getSharedPreferences("mivo", Context.MODE_PRIVATE).run {
            val a = getString("rp.address", null) ?: return null
            ReceiptPrinter(getString("rp.kind", "net")!!, a, getString("rp.name", a)!!, getBoolean("rp.direct", false))
        }
        fun split(a: String): Pair<String, Int> { val p = a.trim().split(':'); return p[0] to (p.getOrNull(1)?.toIntOrNull() ?: 9100) }
        /** Arabic digits are typed on many of the phones here */
        fun clean(typed: String) = typed.trim().map { if (it.isDigit()) '0' + Character.digit(it, 10) else it }.joinToString("").replace('،', '.').replace(',', '.').replace(" ", "")
        fun good(a: String) = Regex("""\d{1,3}(\.\d{1,3}){3}(:\d{2,5})?""").matches(a) && split(a).first.split('.').all { it.toInt() < 256 }

        /** the printers that answer on this phone's own network */
        fun find(): List<String> {
            val mine = NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
                .flatMap { it.inetAddresses.asSequence() }.filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }?.hostAddress ?: return emptyList()
            val net = mine.substringBeforeLast('.')
            val pool = Executors.newFixedThreadPool(48)
            return try {
                pool.invokeAll((1..254).map { n -> Callable { "$net.$n".takeIf { ip -> ip != mine && runCatching { Socket().use { it.connect(InetSocketAddress(ip, 9100), 500) } }.isSuccess } } })
                    .mapNotNull { it.get() }
            } finally { pool.shutdownNow() }
        }
    }
}

object EscPos {
    /** the pages of a receipt's PDF, one under the other, as a printer takes them */
    fun from(pdf: File, dots: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x1B, 0x40)) // wake up, forget old settings
        PdfRenderer(ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
            for (i in 0 until r.pageCount) r.openPage(i).use { p ->
                val k = dots / p.width.toFloat()
                val b = createBitmap(dots, (p.height * k).toInt().coerceIn(1, 16000))
                b.eraseColor(Color.WHITE)
                p.render(b, null, Matrix().apply { setScale(k, k) }, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                picture(b, out)
                b.recycle()
            }
        }
        out.write(byteArrayOf(0x1B, 0x64, 4))        // up past the cutter
        out.write(byteArrayOf(0x1D, 0x56, 0x42, 0))  // cut (a printer without a cutter ignores it)
        return out.toByteArray()
    }

    /** black and white rows, in short bands so a small printer's memory is enough; the empty end of the paper is not fed */
    fun picture(b: Bitmap, out: OutputStream) {
        val w = b.width; val rowBytes = (w + 7) / 8
        val px = IntArray(w)
        val rows = ArrayList<ByteArray>(b.height)
        var last = -1
        for (y in 0 until b.height) {
            b.getPixels(px, 0, w, 0, y, w, 1)
            val row = ByteArray(rowBytes)
            var any = false
            for (x in 0 until w) if (black(px[x], x, y)) { row[x shr 3] = (row[x shr 3].toInt() or (0x80 shr (x and 7))).toByte(); any = true }
            if (any) last = y
            rows.add(row)
        }
        var y = 0
        while (y <= last) {
            val n = minOf(128, last + 1 - y)
            out.write(byteArrayOf(0x1D, 0x76, 0x30, 0, (rowBytes and 255).toByte(), (rowBytes shr 8).toByte(), (n and 255).toByte(), (n shr 8).toByte()))
            for (i in y until y + n) out.write(rows[i])
            y += n
        }
    }

    private val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)
    /** letters stay solid; a logo's middle tones become dots */
    private fun black(c: Int, x: Int, y: Int): Boolean {
        val l = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
        return when { l < 128 -> true; l > 225 -> false; else -> l < 128 + BAYER[(y and 3) * 4 + (x and 3)] * 6 }
    }
}
