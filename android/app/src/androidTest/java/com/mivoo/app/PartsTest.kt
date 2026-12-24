package com.mivoo.app

import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The parts that need a phone but no screen. */
@RunWith(AndroidJUnit4::class)
class PartsTest {
    @Test fun readsABarcode() {
        val b = BitmapFactory.decodeStream(InstrumentationRegistry.getInstrumentation().context.assets.open("ean13.png"))
        assertEquals("6281010001234", Codes.first(Codes.reader().read(b)))
    }

    @Test fun paperEndsWhereTheInkEnds() {
        val b = createBitmap(16, 300); b.eraseColor(Color.WHITE); b.setPixel(0, 0, Color.BLACK); b.setPixel(15, 129, Color.BLACK)
        val o = ByteArrayOutputStream(); EscPos.picture(b, o); val r = o.toByteArray()
        assertArrayEquals(byteArrayOf(0x1D, 0x76, 0x30, 0, 2, 0, 128.toByte(), 0, 0x80.toByte(), 0), r.copyOf(10))
        assertEquals(8 + 128 * 2 + 8 + 2 * 2, r.size)
        assertEquals(1, r.last().toInt())
    }
}
