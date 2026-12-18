package kz.autostock.domain

/** Правила количества в полях форм: шаг кнопками «+»/«−», ограничения, проверка списания. */
object Quantity {

    fun parse(text: String): Int = text.toIntOrNull() ?: 0

    /** Новое значение поля после нажатия «+» (delta = +1) или «−» (delta = -1). */
    fun step(text: String, delta: Int, max: Int? = null): String {
        val next = (parse(text) + delta).coerceAtLeast(0)
        return (if (max != null) minOf(next, max) else next).toString()
    }

    /** Можно ли списать или вернуть [qty] при остатке [available]. */
    fun canWriteOff(qty: Int, available: Int): Boolean = qty in 1..available
}
