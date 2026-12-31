package com.ohansoftwares.ohanpass

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import androidx.core.content.res.ResourcesCompat
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The Emergency Kit as a one-page A4 PDF to print and keep somewhere safe. */
object EmergencyKit {
    fun name() = "OhanPass Emergency Kit ${LocalDate.now()}.pdf"

    fun pdf(c: Context, words: List<String>): ByteArray {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val g = page.canvas
        val dots = ResourcesCompat.getFont(c, R.font.doto)
        val grotesk = ResourcesCompat.getFont(c, R.font.space_grotesk)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; typeface = grotesk }
        val grey = Paint(ink).apply { color = Color.rgb(90, 90, 96) }
        val red = Paint(ink).apply { color = Color.rgb(0xD7, 0x19, 0x21) }

        g.drawText("OHANPASS", 56f, 92f, Paint(ink).apply { typeface = dots; textSize = 40f })
        g.drawText("EMERGENCY KIT", 56f, 132f, Paint(ink).apply { typeface = dots; textSize = 28f })
        g.drawCircle(530f, 80f, 6f, red)
        g.drawText("Made " + LocalDate.now().format(DateTimeFormatter.ofPattern("d MMMM yyyy")), 56f, 160f, Paint(grey).apply { textSize = 12f })

        var y = 210f
        val body = Paint(ink).apply { textSize = 13f }
        listOf(
            "These 12 words open your vault if you forget your master password.",
            "Anyone who has them, and your phone or a backup file, can open it too.",
            "Print this page, keep it somewhere safe, and delete the file.",
        ).forEach { g.drawText(it, 56f, y, body); y += 20f }

        y += 24f
        val box = Paint().apply { color = Color.rgb(236, 236, 238) }
        val num = Paint(grey).apply { textSize = 11f }
        val word = Paint(ink).apply { textSize = 18f; isFakeBoldText = true }
        for (i in words.indices) {
            val col = i % 3; val row = i / 3
            val x = 56f + col * 164f
            val top = y + row * 58f
            g.drawRoundRect(RectF(x, top, x + 152f, top + 46f), 14f, 14f, box)
            g.drawText("%02d".format(i + 1), x + 14f, top + 28f, num)
            g.drawText(words[i], x + 40f, top + 29f, word)
        }
        y += 4 * 58f + 30f

        val small = Paint(grey).apply { textSize = 12f }
        listOf(
            "To use it: open OhanPass, tap \"Forgot it?\" on the lock screen, and type the words in order.",
            "You'll then choose a new master password.",
            "Made a new kit in Settings? Then this one no longer works: keep only the newest.",
        ).forEach { g.drawText(it, 56f, y, small); y += 18f }

        y += 30f
        g.drawText("Master password (optional, write by hand):", 56f, y, small)
        g.drawLine(56f, y + 34f, 539f, y + 34f, Paint(grey).apply { strokeWidth = 0.8f })

        doc.finishPage(page)
        val out = ByteArrayOutputStream()
        doc.writeTo(out); doc.close()
        return out.toByteArray()
    }
}
