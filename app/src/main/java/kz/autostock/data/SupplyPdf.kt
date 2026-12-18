package kz.autostock.data

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import kz.autostock.domain.documentNumber
import kz.autostock.ui.dateTime
import kz.autostock.ui.kzt
import java.io.File
import java.io.FileOutputStream

/**
 * PDF «Документ о поступлении» (A4). Файл лежит в cache/documents и отдаётся через FileProvider.
 * Таблица переносится на следующую страницу, если позиций много.
 */
object SupplyPdf {
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val LEFT = 40f
    private const val BOTTOM = 790f

    fun write(
        context: Context,
        doc: SupplyDocumentEntity,
        items: List<SupplyItemRow>,
        shopName: String = "AutoStock",
    ): File {
        val dir = File(context.cacheDir, "documents").apply { mkdirs() }
        val file = File(dir, "Поставка-${doc.id.toString().padStart(6, '0')}.pdf")

        val pdf = PdfDocument()
        var pageNo = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
        var canvas = page.canvas
        var y = 50f

        val title = Paint().apply { textSize = 18f; isFakeBoldText = true }
        val text = Paint().apply { textSize = 11f }
        val bold = Paint().apply { textSize = 11f; isFakeBoldText = true }

        fun newPageIfNeeded(needed: Float) {
            if (y + needed > BOTTOM) {
                pdf.finishPage(page)
                pageNo++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
                canvas = page.canvas
                y = 50f
            }
        }

        canvas.drawText(shopName, LEFT, y, title)
        y += 26f
        canvas.drawText("Документ о поступлении ${documentNumber(doc.id)}", LEFT, y, bold)
        y += 16f
        canvas.drawText("Дата: ${dateTime(doc.createdAtEpochMs)}", LEFT, y, text)
        y += 16f
        canvas.drawText("Поставщик: ${doc.supplierName.ifBlank { "не указан" }}", LEFT, y, text)
        y += 16f
        if (doc.comment.isNotBlank()) {
            canvas.drawText("Комментарий: ${doc.comment}", LEFT, y, text)
            y += 16f
        }
        if (doc.cancelled) {
            canvas.drawText("ДОКУМЕНТ ОТМЕНЁН", LEFT, y, bold)
            y += 16f
        }
        y += 14f

        val cols = floatArrayOf(LEFT, 60f, 300f, 370f, 455f)
        fun row(a: String, b: String, c: String, d: String, e: String, p: Paint) {
            canvas.drawText(a, cols[0], y, p)
            canvas.drawText(b, cols[1], y, p)
            canvas.drawText(c, cols[2], y, p)
            canvas.drawText(d, cols[3], y, p)
            canvas.drawText(e, cols[4], y, p)
        }
        newPageIfNeeded(20f)
        row("№", "Товар", "Шт.", "За шт.", "Сумма", bold)
        y += 6f
        canvas.drawLine(LEFT, y, PAGE_W - LEFT, y, text)
        y += 14f

        items.forEachIndexed { i, it ->
            newPageIfNeeded(18f)
            row(
                (i + 1).toString(),
                it.productName.take(34),
                "${it.pieces}",
                kzt(it.priceKzt),
                kzt(it.lineTotalKzt),
                text,
            )
            y += 18f
        }

        newPageIfNeeded(60f)
        y += 6f
        canvas.drawLine(LEFT, y, PAGE_W - LEFT, y, text)
        y += 18f
        canvas.drawText("Итого: ${kzt(doc.totalKzt)}", cols[3], y, bold)
        y += 40f
        canvas.drawText("Принял: ____________________", LEFT, y, text)
        canvas.drawText("Подпись", LEFT + 60f, y + 14f, text)

        pdf.finishPage(page)
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
        return file
    }
}
