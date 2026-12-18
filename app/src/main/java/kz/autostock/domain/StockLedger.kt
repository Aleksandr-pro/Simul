package kz.autostock.domain

/**
 * Единственный источник правды по остаткам.
 *
 * Остаток товара никогда не хранится как «ручное» число: он всегда равен сумме
 * движений (поступления, продажи, списания, корректировки, возвраты).
 * Движения не удаляются; ошибки исправляются встречными движениями.
 */
enum class MovementType { OPENING, SUPPLY, SALE, WRITE_OFF, RETURN, ADJUSTMENT, SUPPLY_CANCEL, SUPPLIER_RETURN }

/** delta — изменение количества в штуках (может быть отрицательным). */
data class StockMovement(
    val id: Long,
    val productId: Long,
    val type: MovementType,
    val delta: Int,
    val createdAtEpochMs: Long,
    val refId: Long? = null,
    val comment: String = "",
)

class InsufficientStockException(
    val productId: Long,
    val available: Int,
    val requested: Int,
) : IllegalStateException(
    "Товар $productId: на складе $available шт., запрошено $requested шт."
)

object StockLedger {

    /** Текущий остаток по товару. */
    fun balance(movements: Iterable<StockMovement>, productId: Long): Int =
        movements.asSequence().filter { it.productId == productId }.sumOf { it.delta }

    /** Остатки по всем товарам, которые встречаются в журнале. */
    fun balances(movements: Iterable<StockMovement>): Map<Long, Int> =
        movements.groupingBy { it.productId }.fold(0) { acc, m -> acc + m.delta }

    /**
     * Проверяет, можно ли списать [quantity] штук товара.
     * Бросает [InsufficientStockException], если товара не хватает.
     */
    fun requireAvailable(movements: Iterable<StockMovement>, productId: Long, quantity: Int) {
        require(quantity > 0) { "Количество должно быть больше нуля" }
        val available = balance(movements, productId)
        if (available < quantity) throw InsufficientStockException(productId, available, quantity)
    }

    /**
     * Количество в штуках из упаковок: 10 упаковок по 5 шт. = 50 шт.
     * Не даёт перепутать упаковки и отдельные детали.
     */
    fun piecesFromPacks(packs: Int, piecesPerPack: Int): Int {
        require(packs >= 0 && piecesPerPack > 0) { "Некорректные значения упаковки" }
        return Math.multiplyExact(packs, piecesPerPack)
    }
}
