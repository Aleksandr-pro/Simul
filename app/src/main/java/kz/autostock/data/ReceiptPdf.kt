package kz.autostock.data

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import kz.autostock.domain.PaymentMethod
import kz.autostock.domain.documentNumber
import kz.autostock.ui.dateTime
import kz.autostock.ui.kzt
import java.io.File
import java.io.FileOutputStream

/** PDF чека (A4, одна страница). Отдельно от отчётов этапа 5. Лежит в cache/documents. */
object ReceiptPdf {

    fun write(
        context: Context,
        sale: SaleSummaryRow,
        items: List<SaleItemRow>,
        repayments: List<DebtPaymentEntity>,
        shopName: String = "AutoStock",
    ): File {
        val dir = File(context.cacheDir, "documents").apply { mkdirs() }
        val file = File(dir, "Чек-${sale.id.toString().padStart(6, '0')}.pdf")

        val pdf = PdfDocument()
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val c = page.canvas
        val title = Paint().apply { textSize = 18f; isFakeBoldText = true }
        val text = Paint().apply { textSize = 11f }
        val bold = Paint().apply { textSize = 11f; isFakeBoldText = true }

        var y = 50f
        c.drawText(shopName, 40f, y, title); y += 24f
        c.drawText("Чек ${documentNumber(sale.id)} от ${dateTime(sale.createdAtEpochMs)}", 40f, y, text); y += 18f
        val who = listOf(sale.customerName, sale.customerPhone).filter { it.isNotBlank() }.joinToString(" ")
        if (who.isNotEmpty()) { c.drawText("Покупатель: $who", 40f, y, text); y += 18f }
        val payment = PaymentMethod.values().find { it.name == sale.paymentMethod }?.label ?: sale.paymentMethod
        c.drawText("Оплата: $payment", 40f, y, text); y += 24f

        c.drawText("Товар", 40f, y, bold)
        c.drawText("Кол-во", 300f, y, bold)
        c.drawText("Цена", 370f, y, bold)
        c.drawText("Сумма", 470f, y, bold)
        y += 16f
        for (row in items) {
            c.drawText(row.productName.take(40), 40f, y, text)
            c.drawText(row.quantity.toString(), 300f, y, text)
            c.drawText(kzt(row.unitPriceKzt), 370f, y, text)
            c.drawText(kzt(row.lineTotalKzt), 470f, y, text)
            y += 16f
            if (row.returnedQty > 0) { c.drawText("возвращено ${row.returnedQty} шт.", 52f, y, text); y += 16f }
        }
        y += 10f
        if (sale.discountKzt > 0) { c.drawText("Скидка: ${kzt(sale.discountKzt)}", 370f, y, text); y += 16f }
        c.drawText("Итого: ${kzt(sale.totalKzt)}", 370f, y, bold); y += 16f
        if (sale.returnedKzt > 0) { c.drawText("Возвраты: ${kzt(sale.returnedKzt)}", 370f, y, text); y += 16f }
        c.drawText("Оплачено: ${kzt(sale.paidKzt)}", 370f, y, text); y += 16f
        for (r in repayments) {
            c.drawText("Погашение ${kzt(r.amountKzt)} · ${dateTime(r.createdAtEpochMs)}", 370f, y, text); y += 16f
        }
        if (sale.debtKzt > 0) { c.drawText("Долг: ${kzt(sale.debtKzt)}", 370f, y, bold); y += 16f }
        y += 40f
        c.drawText("Подпись ____________________", 40f, y, text)

        pdf.finishPage(page)
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
        return file
    }
}
