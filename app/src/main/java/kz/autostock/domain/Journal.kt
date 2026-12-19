package kz.autostock.domain

import java.time.LocalDate
import java.time.ZoneId

/** Типы записей журнала (этап 4). Все операции склада, продаж, долгов и изменения карточек. */
enum class JournalKind(val label: String) {
    OPENING("Начальный остаток"),
    SUPPLY("Поступление"),
    SUPPLY_CANCEL("Отмена поступления"),
    SALE("Продажа"),
    RETURN("Возврат покупателя"),
    WRITE_OFF("Списание"),
    SUPPLIER_RETURN("Возврат поставщику"),
    ADJUSTMENT("Корректировка"),
    DEBT_PAYMENT("Погашение долга"),
    PRICE("Изменение цены"),
    CHANGE("Изменение карточки"),
}

fun kindOf(type: MovementType): JournalKind = when (type) {
    MovementType.OPENING -> JournalKind.OPENING
    MovementType.SUPPLY -> JournalKind.SUPPLY
    MovementType.SUPPLY_CANCEL -> JournalKind.SUPPLY_CANCEL
    MovementType.SALE -> JournalKind.SALE
    MovementType.RETURN -> JournalKind.RETURN
    MovementType.WRITE_OFF -> JournalKind.WRITE_OFF
    MovementType.SUPPLIER_RETURN -> JournalKind.SUPPLIER_RETURN
    MovementType.ADJUSTMENT -> JournalKind.ADJUSTMENT
}

enum class JournalPeriod(val label: String) {
    TODAY("Сегодня"), YESTERDAY("Вчера"), LAST_7("7 дней"), LAST_30("30 дней"),
    THIS_MONTH("Этот месяц"), PREV_MONTH("Прошлый месяц"), CUSTOM("Период"), ALL("Всё"),
}

/** Одна запись журнала. details — пары «название — значение» для карточки операции. */
data class JournalEntry(
    val id: Long,
    val timeMs: Long,
    val kind: JournalKind,
    val productName: String,
    val title: String,
    val details: List<Pair<String, String>>,
    val productId: Long? = null,
)

/**
 * Границы периода [from, to) в миллисекундах по местному времени.
 * custom — даты «с» и «по» включительно, нужны только для CUSTOM.
 */
fun periodRange(
    period: JournalPeriod,
    today: LocalDate,
    zone: ZoneId,
    custom: Pair<LocalDate, LocalDate>? = null,
): Pair<Long, Long> {
    fun ms(d: LocalDate): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()
    val tomorrow = today.plusDays(1)
    val monthStart = today.withDayOfMonth(1)
    return when (period) {
        JournalPeriod.TODAY -> ms(today) to ms(tomorrow)
        JournalPeriod.YESTERDAY -> ms(today.minusDays(1)) to ms(today)
        JournalPeriod.LAST_7 -> ms(today.minusDays(6)) to ms(tomorrow)
        JournalPeriod.LAST_30 -> ms(today.minusDays(29)) to ms(tomorrow)
        JournalPeriod.THIS_MONTH -> ms(monthStart) to ms(monthStart.plusMonths(1))
        JournalPeriod.PREV_MONTH -> ms(monthStart.minusMonths(1)) to ms(monthStart)
        JournalPeriod.CUSTOM -> {
            val (from, to) = requireNotNull(custom) { "Укажите даты периода" }
            require(!to.isBefore(from)) { "Дата «по» раньше даты «с»" }
            ms(from) to ms(to.plusDays(1))
        }
        JournalPeriod.ALL -> 0L to Long.MAX_VALUE
    }
}

/** Фильтр журнала: период, тип (null — все), часть названия товара. Записи не меняются. */
fun filterJournal(
    entries: List<JournalEntry>,
    range: Pair<Long, Long>,
    kind: JournalKind?,
    productQuery: String,
): List<JournalEntry> {
    val q = productQuery.trim()
    return entries.filter { e ->
        e.timeMs >= range.first && e.timeMs < range.second &&
            (kind == null || e.kind == kind) &&
            (q.isEmpty() || e.productName.contains(q, ignoreCase = true))
    }
}
