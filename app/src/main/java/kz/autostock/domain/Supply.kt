package kz.autostock.domain

/** Позиция поставки в форме: количество в упаковках, цена за штуку. */
data class SupplyLine(
    val productId: Long,
    val name: String,
    val piecesPerPack: Int,
    val packs: Int,
    val priceKzt: Long,
) {
    val pieces: Int get() = packs * piecesPerPack
    val lineTotalKzt: Long get() = pieces.toLong() * priceKzt
}

fun supplyTotal(lines: List<SupplyLine>): Long = lines.sumOf { it.lineTotalKzt }

/** Номер документа: «№000124». Берётся из порядкового номера записи. */
fun documentNumber(id: Long): String = "№" + id.toString().padStart(6, '0')

/** Причины списания, которые выбирают в форме. */
val WRITE_OFF_REASONS: List<String> = listOf("Испорчен", "Потерян", "Использован", "Другое")
