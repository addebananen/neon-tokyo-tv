package com.lumera.app.remote_input.phone

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrSvgTest {
    /** Draws the SVG's runs back into pixels (4 per module) and reads them with a QR reader. */
    private fun read(svg: String): String {
        val size = Regex("""viewBox="0 0 (\d+) (\d+)"""").find(svg)!!.groupValues[1].toInt()
        val d = Regex("""d="([^"]*)"""").find(svg)!!.groupValues[1]
        val dark = Array(size) { BooleanArray(size) }
        Regex("""M(\d+) (\d+)h(\d+)v1h-\d+z""").findAll(d).forEach { m ->
            val (x, y, w) = m.destructured
            for (i in 0 until w.toInt()) dark[y.toInt()][x.toInt() + i] = true
        }
        val s = 4
        val px = IntArray(size * s * size * s) { i ->
            val x = (i % (size * s)) / s
            val y = (i / (size * s)) / s
            if (dark[y][x]) 0xFF0B1020.toInt() else 0xFFFFFFFF.toInt()
        }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(size * s, size * s, px)))
        return QRCodeReader().decode(bitmap).text
    }

    @Test fun theCodeReadsBackAsThePhonesAddressWithItsKey() {
        val url = "http://192.168.1.57:8765/#k=Zq3x9VbN2pLr7TfK"
        val svg = QrSvg.of(url)
        assertNotNull(svg)
        assertEquals(url, read(svg!!))
    }

    @Test fun darkOnWhiteWithAQuietZone() {
        val svg = QrSvg.of("http://10.0.0.2:8766/#k=abc")!!
        assertTrue(svg.contains("""fill="#fff""""))
        // the first two rows are the quiet zone: no run starts there
        assertTrue(!Regex("""M\d+ [01]h""").containsMatchIn(svg))
    }
}
