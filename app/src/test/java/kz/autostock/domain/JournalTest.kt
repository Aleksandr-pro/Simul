package kz.autostock.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class JournalTest {

    private val utc = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 16)

    private fun ms(d: LocalDate) = d.atStartOfDay(utc).toInstant().toEpochMilli()

    @Test
    fun `today covers the whole day`() {
        assertEquals(ms(today) to ms(today.plusDays(1)), periodRange(JournalPeriod.TODAY, today, utc))
    }

    @Test
    fun `yesterday is the previous day only`() {
        assertEquals(ms(today.minusDays(1)) to ms(today), periodRange(JournalPeriod.YESTERDAY, today, utc))
    }

    @Test
    fun `last 7 days includes today and six days before`() {
        assertEquals(ms(today.minusDays(6)) to ms(today.plusDays(1)), periodRange(JournalPeriod.LAST_7, today, utc))
    }

    @Test
    fun `previous month is the calendar month before this one`() {
        assertEquals(
            ms(LocalDate.of(2026, 11, 1)) to ms(LocalDate.of(2026, 12, 1)),
            periodRange(JournalPeriod.PREV_MONTH, today, utc),
        )
    }

    @Test
    fun `custom period includes both border days`() {
        val from = LocalDate.of(2026, 12, 1)
        val to = LocalDate.of(2026, 12, 3)
        assertEquals(ms(from) to ms(to.plusDays(1)), periodRange(JournalPeriod.CUSTOM, today, utc, from to to))
    }

    @Test
    fun `filter keeps entries in range, of chosen kind and matching product`() {
        val inRange = ms(today) + 1000
        val entries = listOf(
            entry(1, inRange, JournalKind.SALE, "Подшипник 40 мм"),
            entry(2, inRange, JournalKind.WRITE_OFF, "Подшипник 40 мм"),
            entry(3, ms(today.minusDays(3)), JournalKind.SALE, "Фильтр масляный"),
        )
        val range = periodRange(JournalPeriod.TODAY, today, utc)
        val shown = filterJournal(entries, range, kind = JournalKind.SALE, productQuery = "подшип")
        assertEquals(listOf(1L), shown.map { it.id })
    }

    @Test
    fun `filter without kind or product shows everything in range`() {
        val inRange = ms(today) + 5
        val entries = listOf(entry(1, inRange, JournalKind.SUPPLY, "A"), entry(2, inRange, JournalKind.SALE, "B"))
        val all = filterJournal(entries, 0L to Long.MAX_VALUE, kind = null, productQuery = "")
        assertEquals(2, all.size)
    }

    @Test
    fun `every stock movement type has a journal kind`() {
        for (t in MovementType.values()) {
            kindOf(t) // не бросает исключение
        }
        assertEquals(JournalKind.SALE, kindOf(MovementType.SALE))
        assertEquals(JournalKind.SUPPLY_CANCEL, kindOf(MovementType.SUPPLY_CANCEL))
    }

    private fun entry(id: Long, time: Long, kind: JournalKind, product: String) = JournalEntry(
        id = id, timeMs = time, kind = kind, productName = product, title = "", details = emptyList(),
    )
}
