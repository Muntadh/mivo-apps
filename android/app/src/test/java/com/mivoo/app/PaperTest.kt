package com.mivoo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The @page rules Mivo really writes (sim/livedocs.js, liverep.js, label_core.js, parkgate.js…). */
class PaperTest {
    private fun html(rule: String) = "<!doctype html><html><head><style>$rule body{margin:0}</style></head><body>x</body></html>"

    @Test fun receipt80() { val p = Paper(html("@page{size:80mm auto;margin:3mm}")); assertEquals(80f, p.width); assertNull(p.height); assertEquals(3f, p.margin); assertTrue(p.receipt); assertEquals(576, p.dots) }
    @Test fun receipt58() { val p = Paper(html("@page{size:58mm auto;margin:1.5mm}")); assertEquals(1.5f, p.margin); assertTrue(p.receipt); assertEquals(384, p.dots) }
    @Test fun ticketWithALength() { assertTrue(Paper(html("@page{size:80mm 120mm;margin:4mm}")).receipt) }
    @Test fun a4() { val p = Paper(html("@page{size:A4;margin:14mm}")); assertEquals(210f, p.width); assertEquals(297f, p.height); assertEquals(14f, p.margin); assertFalse(p.receipt) }
    @Test fun a4Uneven() { assertEquals(16f, Paper(html("@page{size:A4;margin:16mm 15mm}")).margin) }
    @Test fun label() { val p = Paper(html("@page{size:50mm 30mm;margin:0}")); assertEquals(0f, p.margin); assertFalse(p.receipt) }
    @Test fun labelAsWideAsARoll() { assertFalse(Paper(html("@page{size:58mm 40mm;margin:0}")).receipt) }
    @Test fun noRule() { val p = Paper(html("")); assertEquals(210f, p.width); assertFalse(p.receipt) }
    @Test fun ruleFromTheSiteItself() { assertEquals(12f, Paper(html(""), "@page { size: a4; margin: 12mm; }").margin) }
    @Test fun ruleIsTakenOut() { assertFalse(Paper.without(html("@page{size:80mm auto;margin:3mm}")).contains("@page")) }

    @Test fun printerAddress() {
        assertTrue(ReceiptPrinter.good("192.168.123.100")); assertTrue(ReceiptPrinter.good("10.0.0.5:9101"))
        assertFalse(ReceiptPrinter.good("192.168.1")); assertFalse(ReceiptPrinter.good("300.1.1.1")); assertFalse(ReceiptPrinter.good(""))
        assertEquals("192.168.1.100", ReceiptPrinter.clean(" ١٩٢.١٦٨.١.١٠٠ "))
        assertEquals("10.0.0.5" to 9101, ReceiptPrinter.split("10.0.0.5:9101")); assertEquals("10.0.0.5" to 9100, ReceiptPrinter.split("10.0.0.5"))
    }
}
