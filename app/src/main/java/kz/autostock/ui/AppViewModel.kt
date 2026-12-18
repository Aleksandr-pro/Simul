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
import kz.autostock.data.SaleItemRow
import kz.autostock.data.SaleReturnRow
import kz.autostock.data.SaleSummaryRow
import kz.autostock.data.CartDraftEntity
import kz.autostock.data.DebtPaymentEntity
import kz.autostock.data.SalesSummary
import kz.autostock.domain.DraftLine
import kz.autostock.domain.PaymentMethod
import kz.autostock.domain.ProductFilterState
import kz.autostock.domain.allocate
import kz.autostock.domain.checkDiscountOff
import kz.autostock.domain.decodeDraft
import kz.autostock.domain.encodeDraft
import kz.autostock.domain.lineTotal
import kz.autostock.domain.productDiscount
import kz.autostock.domain.UNITS
import kz.autostock.domain.applyFilter
import kz.autostock.domain.newInternalBarcode
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar

data class CartLine(
    val productId: Long,
    val name: String,
    val quantity: Int,
    val unitPriceKzt: Long,
    val discountPercent: Int,
    val discountPerUnitKzt: Long = 0,
) {
    val lineTotalKzt: Long get() = lineTotal(unitPriceKzt, quantity, discountPercent, discountPerUnitKzt)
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
        val discountKind = input.discountKind.takeIf { it == "PERCENT" || it == "AMOUNT" } ?: "NONE"
        val discountValue = if (discountKind == "NONE") 0 else {
            input.discountValue.trim().toIntOrNull()?.takeIf { it > 0 }
                ?: throw IllegalArgumentException("Скидка — целое число больше нуля")
        }
        if (discountKind == "PERCENT") require(discountValue <= 100) { "Скидка в процентах — не больше 100" }
        val discountUntil = try {
            endOfDayMs(input.discountUntil)
        } catch (e: java.time.format.DateTimeParseException) {
            throw IllegalArgumentException("Срок скидки — в формате дд.мм.гггг")
        }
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
            discountKind = discountKind,
            discountValue = discountValue,
            discountUntilEpochMs = discountUntil,
            discountOn = input.discountOn,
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

    /** Добавляет товар в чек. Скидка из карточки товара применяется сразу, если она действует. */
    fun addToCart(product: ProductRow) {
        val current = _cart.value
        val existing = current.find { it.productId == product.id }
        if (existing != null) {
            if (existing.quantity + 1 > product.balance) {
                _message.value = "На складе только ${product.balance} ${product.unit}"
                return
            }
            _cart.value = current.map { if (it.productId == product.id) it.copy(quantity = it.quantity + 1) else it }
        } else {
            if (product.balance < 1) {
                _message.value = "Товара нет на складе"
                return
            }
            val off = productDiscount(
                product.discountKind, product.discountValue, product.discountUntilEpochMs,
                product.discountOn, System.currentTimeMillis(),
            )
            _cart.value = current + CartLine(
                product.id, product.name, 1, product.retailPriceKzt, off.percent, off.amountPerUnitKzt,
            )
        }
    }

    /** Меняет количество в чеке. Сверх остатка не даёт, сообщает, сколько есть. */
    fun changeQuantity(productId: Long, delta: Int) {
        val balance = products.value.find { it.id == productId }?.balance ?: 0
        val line = _cart.value.find { it.productId == productId } ?: return
        val next = line.quantity + delta
        if (next > balance) {
            _message.value = "На складе только $balance шт."
            return
        }
        _cart.value = _cart.value.mapNotNull {
            if (it.productId != productId) it
            else if (next <= 0) null else it.copy(quantity = next)
        }
    }

    fun setDiscount(productId: Long, percent: Int) {
        val p = percent.coerceIn(0, 100)
        _cart.value = _cart.value.map { if (it.productId == productId) it.copy(discountPercent = p) else it }
    }

    fun clearCart() { _cart.value = emptyList() }

    /**
     * Оформление чека. paidKzt = null — оплачено полностью. Меньше суммы — продажа в долг
     * (нужен покупатель). Скидка на чек распределяется по строкам пропорционально.
     */
    fun checkout(
        payment: PaymentMethod,
        customerName: String,
        customerPhone: String,
        paidKzt: Long?,
        checkPercent: Int,
        checkAmountKzt: Long,
        comment: String = "",
        onDone: (Long) -> Unit = {},
    ) {
        viewModelScope.launch {
            try {
                val lines = _cart.value
                require(lines.isNotEmpty()) { "Корзина пуста" }
                val now = System.currentTimeMillis()
                val gross = lines.sumOf { it.unitPriceKzt * it.quantity }
                val afterLines = lines.map { it.lineTotalKzt }
                val sumLines = afterLines.sum()
                val total = sumLines - checkDiscountOff(sumLines, checkPercent, checkAmountKzt)
                val paid = paidKzt ?: total
                val itemTotals = allocate(total, afterLines)
                val sale = SaleEntity(
                    createdAtEpochMs = now,
                    paymentMethod = payment.name,
                    subtotalKzt = gross,
                    discountKzt = gross - total,
                    totalKzt = total,
                    customerName = customerName.trim(),
                    customerPhone = customerPhone.trim(),
                    paidKzt = paid,
                    comment = comment.trim(),
                )
                val items = lines.mapIndexed { i, l ->
                    SaleItemEntity(
                        saleId = 0,
                        productId = l.productId,
                        quantity = l.quantity,
                        unitPriceKzt = l.unitPriceKzt,
                        discountKzt = l.unitPriceKzt * l.quantity - itemTotals[i],
                        lineTotalKzt = itemTotals[i],
                    )
                }
                val id = db.operations().recordSale(sale, items, now)
                _cart.value = emptyList()
                _message.value = if (paid < total) "Продажа в долг: ${total - paid} ₸" else "Продажа оформлена"
                onDone(id)
            } catch (e: Exception) {
                _message.value = e.message ?: "Ошибка"
            }
        }
    }

    // ---- черновики корзины ----

    val drafts: StateFlow<List<CartDraftEntity>> =
        db.salesJournal().observeDrafts().stateIn(viewModelScope, started, emptyList())

    /** Сохраняет текущую корзину как черновик и очищает чек. */
    fun saveDraft(title: String) {
        viewModelScope.launch {
            try {
                val lines = _cart.value
                require(lines.isNotEmpty()) { "Корзина пуста" }
                db.salesJournal().insertDraft(
                    CartDraftEntity(
                        title = title.trim().ifEmpty { "Черновик ${System.currentTimeMillis() % 100000}" },
                        createdAtEpochMs = System.currentTimeMillis(),
                        payload = encodeDraft(lines.map { DraftLine(it.productId, it.quantity, it.discountPercent, it.discountPerUnitKzt) }),
                    )
                )
                _cart.value = emptyList()
                _message.value = "Черновик сохранён"
            } catch (e: Exception) {
                _message.value = e.message ?: "Ошибка"
            }
        }
    }

    /** Возвращает черновик в чек (черновик при этом удаляется из списка). */
    fun openDraft(id: Long) {
        viewModelScope.launch {
            try {
                val d = db.salesJournal().draft(id) ?: error("Черновик не найден")
                val byId = products.value.associateBy { it.id }
                _cart.value = decodeDraft(d.payload).mapNotNull { line ->
                    val p = byId[line.productId] ?: return@mapNotNull null
                    CartLine(p.id, p.name, line.quantity, p.retailPriceKzt, line.percent, line.amountPerUnit)
                }
                db.salesJournal().deleteDraft(id)
                _message.value = "Черновик открыт"
            } catch (e: Exception) {
                _message.value = e.message ?: "Ошибка"
            }
        }
    }

    fun deleteDraft(id: Long) {
        viewModelScope.launch { db.salesJournal().deleteDraft(id) }
    }

    // ---- чеки, долги, возвраты ----

    val sales: StateFlow<List<SaleSummaryRow>> =
        db.salesJournal().observeSales().stateIn(viewModelScope, started, emptyList())

    val saleReturns: StateFlow<List<SaleReturnRow>> =
        db.salesJournal().observeReturns().stateIn(viewModelScope, started, emptyList())

    /** Данные чека для просмотра и PDF: сам чек, позиции и погашения. */
    fun loadReceipt(saleId: Long, onReady: (SaleSummaryRow, List<SaleItemRow>, List<DebtPaymentEntity>) -> Unit) {
        viewModelScope.launch {
            val sale = db.salesJournal().sale(saleId)
            if (sale == null) {
                _message.value = "Чек не найден"
            } else {
                onReady(sale, db.salesJournal().items(saleId), db.salesJournal().repayments(saleId))
            }
        }
    }

    fun loadSaleItems(saleId: Long, onReady: (List<SaleItemRow>) -> Unit) {
        viewModelScope.launch { onReady(db.salesJournal().items(saleId)) }
    }

    fun recordDebtPayment(saleId: Long, amountKzt: Long, method: PaymentMethod) =
        launchSafe("Оплата по долгу принята") {
            db.operations().recordDebtPayment(saleId, amountKzt, method.name, System.currentTimeMillis())
        }

    fun recordSaleReturn(saleItemId: Long, quantity: Int, reason: String, toStock: Boolean) =
        launchSafe(if (toStock) "Возврат на склад оформлен" else "Возврат списан") {
            db.operations().recordReturn(saleItemId, quantity, reason.trim(), toStock, System.currentTimeMillis())
        }

    /** Конец дня по местному времени для срока скидки. Формат даты: dd.MM.yyyy. */
    fun endOfDayMs(dateText: String): Long? {
        val t = dateText.trim()
        if (t.isEmpty()) return null
        val date = LocalDate.parse(t, DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        return date.atTime(23, 59, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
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
