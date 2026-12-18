package kz.autostock.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun kzt(value: Long): String = "%,d ₸".format(Locale.US, value).replace(',', ' ')

fun dateTime(epochMs: Long): String =
    SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(epochMs))

fun movementTitle(type: String): String = when (type) {
    "OPENING" -> "Начальный остаток"
    "SUPPLY" -> "Поставка"
    "SALE" -> "Продажа"
    "WRITE_OFF" -> "Списание"
    "RETURN" -> "Возврат"
    "ADJUSTMENT" -> "Корректировка"
    "SUPPLY_CANCEL" -> "Отмена поставки"
    "SUPPLIER_RETURN" -> "Возврат поставщику"
    else -> type
}

val PAYMENT_METHODS = listOf("Наличные", "Карта", "Перевод")
