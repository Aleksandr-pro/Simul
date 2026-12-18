package kz.autostock.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kz.autostock.data.AutoStockDatabase
import kz.autostock.data.PriceHistoryRow
import kz.autostock.data.SupplierReturnRow
import kz.autostock.data.SupplyDocumentEntity
import kz.autostock.data.SupplyItemRow
import kz.autostock.data.SupplyLineInput
import kz.autostock.data.WriteOffRow
import kz.autostock.data.MovementRow
import kz.autostock.data.ProductEntity
import kz.autostock.data.ProductRow
import kz.autostock.data.SaleEntity
import kz.autostock.data.SaleItemEntity
import kz.autostock.data.SalesSummary
import kz.autostock.domain.ProductFilterState
import kz.autostock.domain.UNITS
import kz.autostock.domain.applyFilter
import kz.autostock.domain.newInternalBarcode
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

    /** Все товары, включая архив. */
    val allProducts: StateFlow<List<ProductRow>> =
        db.products().observeAll().stateIn(viewModelScope, started, emptyList())

    /** Только активные товары: для продажи и прихода. */
    val products: StateFlow<List<ProductRow>> =
        allProducts.map { list -> list.filter { !it.archived } }.stateIn(viewModelScope, started, emptyList())

    val categories: StateFlow<List<String>> = allProducts
        .map { list -> list.map { it.category }.filter { it.isNotBlank() }.distinct().sorted() }
        .stateIn(viewModelScope, started, emptyList())

    private val _filter = MutableStateFlow(ProductFilterState())
    val filter: StateFlow<ProductFilterState> = _filter.asStateFlow()

    val visibleProducts: StateFlow<List<ProductRow>> =
        combine(allProducts, _filter) { list, f -> list.applyFilter(f) }
            .stateIn(viewModelScope, started, emptyList())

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

    fun notify(text: String) { _message.value = text }

    fun updateFilter(transform: (ProductFilterState) -> ProductFilterState) {
        _filter.value = transform(_filter.value)
    }

    // ---- карточка товара ----

    /** Сохраняет карточку. Вызывает onSaved только при успехе, при ошибке остаётся в форме. */
    fun saveProduct(input: ProductInput, onSaved: () -> Unit) {
        viewModelScope.launch {
            try {
                saveInternal(input)
                _message.value = "Карточка сохранена"
                onSaved()
            } catch (e: Exception) {
                _message.value = e.message ?: "Ошибка сохранения"
            }
        }
    }

    private suspend fun saveInternal(input: ProductInput) {
        val name = input.name.trim()
        require(name.isNotEmpty()) { "Введите название" }
        val sku = input.sku.trim()
        require(sku.isNotEmpty()) { "Введите артикул" }
        require(input.unit in UNITS) { "Выберите единицу учёта" }
        val pieces = input.piecesPerPack.toIntOrNull() ?: 0
        require(pieces > 0) { "В упаковке должно быть хотя бы 1 шт." }
        val purchase = input.purchasePrice.toLongOrNull() ?: 0L
        val retail = input.retailPrice.toLongOrNull() ?: 0L
        require(purchase >= 0 && retail >= 0) { "Цены не могут быть отрицательными" }
        val minStock = input.minStock.toIntOrNull() ?: 0
        require(minStock >= 0) { "Минимальный остаток не может быть отрицательным" }
        val diameter = input.diameterMm.trim().takeIf { it.isNotEmpty() }?.let {
            it.toIntOrNull()?.takeIf { d -> d > 0 } ?: throw IllegalArgumentException("Диаметр — целое число мм")
        }
        val barcode = input.barcode.trim().ifEmpty { null }
        require(db.products().countSku(sku, input.id) == 0) { "Артикул «$sku» уже занят" }
        if (barcode != null) {
            require(db.products().countBarcode(barcode, input.id) == 0) { "Этот штрихкод уже у другого товара" }
        }
        val entity = ProductEntity(
            id = input.id,
            name = name,
            sku = sku,
            category = input.category.trim(),
            diameterMm = diameter,
            piecesPerPack = pieces,
            purchasePriceKzt = purchase,
            retailPriceKzt = retail,
            minStock = minStock,
            archived = input.archived,
            createdAtEpochMs = input.createdAtEpochMs,
            unit = input.unit,
            family = input.family.trim().ifEmpty { null },
            variantLabel = input.variantLabel.trim(),
            barcode = barcode,
            storageLocation = input.storageLocation.trim(),
            supplierName = input.supplierName.trim(),
            specs = input.specs.trim(),
            note = input.note.trim(),
            photoPaths = input.photoPaths.joinToString("\n"),
            lastSupplyAtEpochMs = input.lastSupplyAtEpochMs,
        )
        if (input.id == 0L) db.products().insert(entity) else db.products().update(entity)
    }

    /** Копия карточки для похожего товара или варианта. Артикул и штрихкод получают новые значения. */
    fun duplicate(id: Long, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            try {
                val src = db.products().entity(id) ?: error("Товар не найден")
                var n = 2
                var sku = "${src.sku}-2"
                while (db.products().countSku(sku, 0) > 0) {
                    n++
                    sku = "${src.sku}-$n"
                }
                val newId = db.products().insert(
                    src.copy(id = 0, sku = sku, barcode = null, archived = false, lastSupplyAtEpochMs = null)
                )
                _message.value = "Копия создана: проверьте артикул и штрихкод"
                onDone(newId)
            } catch (e: Exception) {
                _message.value = e.message ?: "Ошибка копирования"
            }
        }
    }

    fun setArchived(id: Long, archived: Boolean) {
        viewModelScope.launch {
            db.products().setArchived(id, archived)
            _message.value = if (archived) "Товар убран в архив" else "Товар возвращён из архива"
        }
    }

    fun requestInternalBarcode(onReady: (String) -> Unit) {
        viewModelScope.launch {
            var code = newInternalBarcode()
            while (db.products().countBarcode(code, 0) > 0) code = newInternalBarcode()
            onReady(code)
        }
    }

    // ---- операции склада ----

    fun recordSupply(productId: Long, packs: Int, purchasePriceKzt: Long) =
        launchSafe("Поставка принята") {
            db.operations().recordQuickSupply(productId, packs, purchasePriceKzt, System.currentTimeMillis())
        }

    fun cancelSupply(movementId: Long) =
        launchSafe("Поставка отменена встречным движением") {
            db.operations().cancelSupply(movementId, System.currentTimeMillis())
        }

    fun cancelSupplyDocument(docId: Long) =
        launchSafe("Поставка отменена целиком") {
            db.operations().cancelSupplyDocument(docId, System.currentTimeMillis())
        }

    // ---- поставки, списания, возвраты, цены ----

    val supplyDocuments: StateFlow<List<SupplyDocumentEntity>> =
        db.supplyQueries().observeDocuments().stateIn(viewModelScope, started, emptyList())

    val priceHistory: StateFlow<List<PriceHistoryRow>> =
        db.supplyQueries().observePriceHistory().stateIn(viewModelScope, started, emptyList())

    val writeOffs: StateFlow<List<WriteOffRow>> =
        db.writeOffs().observeAll().stateIn(viewModelScope, started, emptyList())

    val supplierReturns: StateFlow<List<SupplierReturnRow>> =
        db.supplierReturns().observeAll().stateIn(viewModelScope, started, emptyList())

    fun observeSupplyItems(docId: Long): StateFlow<List<SupplyItemRow>> =
        db.supplyQueries().observeItems(docId).stateIn(viewModelScope, started, emptyList())

    /** Документ поступления из формы. onDone получает id документа при успехе. */
    fun recordSupplyDocument(
        supplierName: String,
        comment: String,
        lines: List<SupplyLineInput>,
        onDone: (Long) -> Unit,
    ) {
        viewModelScope.launch {
            try {
                val id = db.operations().recordSupplyDocument(
                    supplierName.trim(), comment.trim(), lines, System.currentTimeMillis(),
                )
                _message.value = "Поставка принята"
                onDone(id)
            } catch (e: Exception) {
                _message.value = e.message ?: "Ошибка"
            }
        }
    }

    /** Данные для PDF документа поступления. */
    fun loadSupplyForPdf(docId: Long, onReady: (SupplyDocumentEntity, List<SupplyItemRow>) -> Unit) {
        viewModelScope.launch {
            val doc = db.supplyQueries().getDocument(docId)
            if (doc == null) {
                _message.value = "Документ не найден"
            } else {
                onReady(doc, db.supplyQueries().getItems(docId))
            }
        }
    }

    fun recordWriteOff(
        productId: Long,
        quantity: Int,
        reason: String,
        comment: String = "",
        photoPath: String? = null,
    ) = launchSafe("Списание записано") {
        db.operations().recordWriteOff(productId, quantity, reason, comment.trim(), photoPath, System.currentTimeMillis())
    }

    fun recordSupplierReturn(productId: Long, quantity: Int, supplierName: String, reason: String) =
        launchSafe("Возврат поставщику записан") {
            db.operations().recordSupplierReturn(
                productId, quantity, supplierName.trim(), reason.trim(), System.currentTimeMillis(),
            )
        }

    /** Быстрое создание товара прямо из формы поставки. Выбрать его можно сразу после сохранения. */
    fun createQuickProduct(name: String, sku: String, piecesPerPack: String, retailPrice: String) =
        saveProduct(
            ProductInput(
                name = name,
                sku = sku,
                piecesPerPack = piecesPerPack.ifBlank { "1" },
                retailPrice = retailPrice.ifBlank { "0" },
            )
        ) {}

    // ---- корзина продажи ----

    fun addToCart(product: ProductRow) {
        val current = _cart.value
        val existing = current.find { it.productId == product.id }
        _cart.value = if (existing != null) {
            current.map { if (it.productId == product.id) it.copy(quantity = it.quantity + 1) else it }
        } else {
            current + CartLine(product.id, product.name, 1, product.retailPriceKzt, 0)
        }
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
