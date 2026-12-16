package kz.autostock.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kz.autostock.data.AutoStockDatabase
import kz.autostock.data.MovementRow
import kz.autostock.data.ProductEntity
import kz.autostock.data.ProductRow
import kz.autostock.data.SaleEntity
import kz.autostock.data.SaleItemEntity
import kz.autostock.data.SalesSummary
import java.util.Calendar

data class CartLine(
    val productId: Long,
    val name: String,
    val quantity: Int,
    val unitPriceKzt: Long,
    val discountPercent: Int,
) {
    val lineTotalKzt: Long get() = unitPriceKzt * quantity * (100 - discountPercent) / 100
}

class AppViewModel(private val db: AutoStockDatabase) : ViewModel() {

    private val started = SharingStarted.WhileSubscribed(5_000)

    val products: StateFlow<List<ProductRow>> =
        db.products().observeRows().stateIn(viewModelScope, started, emptyList())

    val movements: StateFlow<List<MovementRow>> =
        db.movements().observeRecent().stateIn(viewModelScope, started, emptyList())

    val totalUnits: StateFlow<Int> =
        db.movements().observeTotalUnits().stateIn(viewModelScope, started, 0)

    val todaySales: StateFlow<SalesSummary> =
        db.sales().observeSince(startOfTodayMs()).stateIn(viewModelScope, started, SalesSummary(0, 0))

    val lowStock: StateFlow<List<ProductRow>> =
        products.map { list -> list.filter { it.balance <= it.minStock } }
            .stateIn(viewModelScope, started, emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _cart = MutableStateFlow<List<CartLine>>(emptyList())
    val cart: StateFlow<List<CartLine>> = _cart.asStateFlow()

    fun clearMessage() { _message.value = null }

    fun addProduct(
        name: String,
        sku: String,
        category: String,
        diameterMm: Int?,
        piecesPerPack: Int,
        purchasePriceKzt: Long,
        retailPriceKzt: Long,
        minStock: Int,
    ) = launchSafe("Товар «$name» добавлен") {
        require(name.isNotBlank()) { "Введите название" }
        require(sku.isNotBlank()) { "Введите артикул" }
        require(piecesPerPack > 0) { "В упаковке должно быть хотя бы 1 шт." }
        require(retailPriceKzt >= 0 && purchasePriceKzt >= 0) { "Цены не могут быть отрицательными" }
        require(db.products().countBySku(sku.trim()) == 0) { "Артикул «$sku» уже есть" }
        db.products().insert(
            ProductEntity(
                name = name.trim(),
                sku = sku.trim(),
                category = category.trim().ifEmpty { "Без категории" },
                diameterMm = diameterMm,
                piecesPerPack = piecesPerPack,
                purchasePriceKzt = purchasePriceKzt,
                retailPriceKzt = retailPriceKzt,
                minStock = minStock,
                createdAtEpochMs = System.currentTimeMillis(),
            )
        )
    }

    fun recordSupply(productId: Long, packs: Int, purchasePriceKzt: Long) =
        launchSafe("Поставка принята") {
            db.operations().recordSupply(productId, packs, purchasePriceKzt, System.currentTimeMillis())
        }

    fun cancelSupply(movementId: Long) =
        launchSafe("Поставка отменена встречным движением") {
            db.operations().cancelSupply(movementId, System.currentTimeMillis())
        }

    fun recordWriteOff(productId: Long, quantity: Int, reason: String) =
        launchSafe("Списание записано") {
            db.operations().recordWriteOff(productId, quantity, reason.ifBlank { "списание" }, System.currentTimeMillis())
        }

    // ---- корзина продажи ----

    fun addToCart(product: ProductRow) {
        val current = _cart.value
        val existing = current.find { it.productId == product.id }
        val updated = if (existing != null) {
            current.map { if (it.productId == product.id) it.copy(quantity = it.quantity + 1) else it }
        } else {
            current + CartLine(product.id, product.name, 1, product.retailPriceKzt, 0)
        }
        _cart.value = updated
    }

    fun changeQuantity(productId: Long, delta: Int) {
        _cart.value = _cart.value.mapNotNull {
            if (it.productId != productId) it
            else {
                val q = it.quantity + delta
                if (q <= 0) null else it.copy(quantity = q)
            }
        }
    }

    fun setDiscount(productId: Long, percent: Int) {
        val p = percent.coerceIn(0, 100)
        _cart.value = _cart.value.map { if (it.productId == productId) it.copy(discountPercent = p) else it }
    }

    fun clearCart() { _cart.value = emptyList() }

    fun checkout(paymentMethod: String) = launchSafe("Продажа оформлена") {
        val lines = _cart.value
        require(lines.isNotEmpty()) { "Корзина пуста" }
        val now = System.currentTimeMillis()
        val subtotal = lines.sumOf { it.unitPriceKzt * it.quantity }
        val total = lines.sumOf { it.lineTotalKzt }
        val sale = SaleEntity(
            createdAtEpochMs = now,
            paymentMethod = paymentMethod,
            subtotalKzt = subtotal,
            discountKzt = subtotal - total,
            totalKzt = total,
        )
        val items = lines.map {
            SaleItemEntity(
                saleId = 0,
                productId = it.productId,
                quantity = it.quantity,
                unitPriceKzt = it.unitPriceKzt,
                discountKzt = it.unitPriceKzt * it.quantity - it.lineTotalKzt,
                lineTotalKzt = it.lineTotalKzt,
            )
        }
        db.operations().recordSale(sale, items, now)
        _cart.value = emptyList()
    }

    private fun launchSafe(success: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            _message.value = try {
                block()
                success
            } catch (e: Exception) {
                e.message ?: "Ошибка"
            }
        }
    }

    companion object {
        fun factory(db: AutoStockDatabase): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = AppViewModel(db) as T
            }

        fun startOfTodayMs(): Long = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
