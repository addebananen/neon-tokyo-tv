package com.lumera.app.remote_input.phone

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * A QR code as a small SVG, for the phone's page: one module per unit, dark runs drawn as one path
 * on white (a camera reads dark on light best), with a quiet zone of [margin] modules round it.
 */
object QrSvg {
    fun of(text: String, margin: Int = 2): String? = runCatching {
        val hints = mapOf(EncodeHintType.MARGIN to margin, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)
        // (size 0 asks for the matrix itself: one pixel per module)
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
        val path = StringBuilder()
        for (y in 0 until m.height) {
            var x = 0
            while (x < m.width) {
                if (!m[x, y]) { x++; continue }
                val start = x
                while (x < m.width && m[x, y]) x++
                path.append("M").append(start).append(' ').append(y).append('h').append(x - start).append("v1h-").append(x - start).append('z')
            }
        }
        """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${m.width} ${m.height}" shape-rendering="crispEdges">""" +
            """<rect width="100%" height="100%" fill="#fff"/><path fill="#0B1020" d="$path"/></svg>"""
    }.getOrNull()
}
