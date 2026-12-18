package kz.autostock.domain

/** Способы оплаты в чеке. Хранятся в базе по имени enum. */
enum class PaymentMethod(val label: String) {
    CASH("Наличные"), CARD("Карта"), TRANSFER("Перевод"), OTHER("Другое"),
}

/** Скидка товара, которая действует сейчас: процент и сумма за штуку. */
data class ProductDiscountOff(val percent: Int, val amountPerUnitKzt: Long)

/**
 * Скидка на товар из карточки. kind: "NONE", "PERCENT" или "AMOUNT".
 * Действует, если включена и срок (до конца дня untilMs) не истёк.
 */
fun productDiscount(kind: String, value: Int, untilMs: Long?, on: Boolean, nowMs: Long): ProductDiscountOff {
    if (!on || kind == "NONE" || value <= 0) return ProductDiscountOff(0, 0)
    if (untilMs != null && nowMs > untilMs) return ProductDiscountOff(0, 0)
    return when (kind) {
        "PERCENT" -> ProductDiscountOff(value.coerceAtMost(100), 0)
        "AMOUNT" -> ProductDiscountOff(0, value.toLong())
        else -> ProductDiscountOff(0, 0)
    }
}

/** Сумма строки чека: цена × количество минус скидка в процентах и суммой за штуку. Не меньше нуля. */
fun lineTotal(unitPrice: Long, quantity: Int, percent: Int, amountPerUnit: Long): Long {
    val gross = unitPrice * quantity
    val off = gross * percent.coerceIn(0, 100) / 100 + amountPerUnit * quantity
    return (gross - off).coerceAtLeast(0)
}

/** Скидка на весь чек: процент от суммы плюс сумма, но не больше самой суммы. */
fun checkDiscountOff(subtotal: Long, percent: Int, amount: Long): Long =
    (subtotal * percent.coerceIn(0, 100) / 100 + amount.coerceAtLeast(0)).coerceAtMost(subtotal.coerceAtLeast(0))

/**
 * Делит [total] между строками пропорционально [weights] так, чтобы сумма совпала с total.
 * Остаток от округления уходит последней строке.
 */
fun allocate(total: Long, weights: List<Long>): List<Long> {
    if (weights.isEmpty()) return emptyList()
    val sum = weights.sum()
    if (sum <= 0L) return List(weights.size) { 0L }.let { it.toMutableList().also { l -> l[l.lastIndex] = total } }
    val parts = weights.map { total * it / sum }.toMutableList()
    parts[parts.lastIndex] += total - parts.sum()
    return parts
}

/** Долг по чеку: сумма чека после возвратов минус оплачено и погашено. */
fun debtOf(netTotal: Long, paid: Long, repaid: Long): Long = (netTotal - paid - repaid).coerceAtLeast(0)

/** Погашение долга: сумма должна быть больше нуля и не больше долга. */
fun repayable(debt: Long, amount: Long) {
    require(debt > 0) { "Долга по чеку нет" }
    require(amount > 0) { "Сумма должна быть больше нуля" }
    require(amount <= debt) { "Сумма больше долга (${debt} ₸)" }
}

/** Возврат части строки: сумма пропорциональна проданному количеству. */
fun returnAmount(lineTotal: Long, soldQty: Int, qty: Int): Long {
    require(qty > 0 && qty <= soldQty) { "Количество для возврата больше проданного" }
    return lineTotal * qty / soldQty
}

/** Сколько ещё можно вернуть по позиции. */
fun returnable(sold: Int, returned: Int): Int = (sold - returned).coerceAtLeast(0)

/** Строка черновика корзины: что выбрано и какая скидка. */
data class DraftLine(val productId: Long, val quantity: Int, val percent: Int, val amountPerUnit: Long)

/** Черновик хранится одной строкой: «товар:кол-во:процент:сумма;…». */
fun encodeDraft(lines: List<DraftLine>): String =
    lines.joinToString(";") { "${it.productId}:${it.quantity}:${it.percent}:${it.amountPerUnit}" }

fun decodeDraft(payload: String): List<DraftLine> =
    payload.split(";").filter { it.isNotBlank() }.map {
        val p = it.split(":")
        DraftLine(p[0].toLong(), p[1].toInt(), p[2].toInt(), p[3].toLong())
    }
