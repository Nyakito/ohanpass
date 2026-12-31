package com.ohansoftwares.ohanpass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader
import com.google.zxing.qrcode.QRCodeReader

/** Finds QR codes in camera frames and in screenshots, with ZXing, on the phone. */
object Qr {
    private val hints = mapOf(DecodeHintType.TRY_HARDER to true)

    /** One camera frame's brightness plane. */
    fun frame(luma: ByteArray, stride: Int, width: Int, height: Int): String? {
        val reader = QRCodeReader()
        return try {
            reader.decode(BinaryBitmap(HybridBinarizer(PlanarYUVLuminanceSource(luma, stride, height, 0, 0, width, height, false))), hints).text
        } catch (_: ReaderException) { null } finally { reader.reset() }
    }

    /** Every QR code in a picture, such as a screenshot of a site's 2FA setup page. */
    fun picture(c: Context, uri: Uri): List<String> {
        val src = ImageDecoder.createSource(c.contentResolver, uri)
        val bmp = ImageDecoder.decodeBitmap(src) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            // Big photos are shrunk: a QR code needs far fewer pixels than a camera takes.
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > 2400) d.setTargetSampleSize((longest + 2399) / 2400)
        }
        return read(bmp)
    }

    private fun read(b: Bitmap): List<String> {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        val src: LuminanceSource = RGBLuminanceSource(b.width, b.height, px)
        // Light-on-dark codes (dark-mode setup pages) are read inverted.
        for (s in listOf(src, src.invert())) for (bin in listOf(HybridBinarizer(s), GlobalHistogramBinarizer(s))) {
            val found = try { QRCodeMultiReader().decodeMultiple(BinaryBitmap(bin), hints).map { it.text } } catch (_: ReaderException) { emptyList() }
            if (found.isNotEmpty()) return found.distinct()
        }
        return emptyList()
    }
}
