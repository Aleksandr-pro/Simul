package kz.autostock.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import kotlinx.coroutines.launch
import kz.autostock.data.PhotoStore
import kz.autostock.data.ProductRow
import kz.autostock.data.SupplyDocumentEntity
import kz.autostock.data.SupplyItemRow
import kz.autostock.data.SupplyLineInput
import kz.autostock.data.SupplyPdf
import kz.autostock.domain.Quantity
import kz.autostock.domain.SupplyLine
import kz.autostock.domain.WRITE_OFF_REASONS
import kz.autostock.domain.documentNumber
import kz.autostock.domain.supplyTotal

private val SUPPLY_SECTIONS = listOf("Поставка", "Документы", "Списания", "Возвраты", "Цены")

/** Раздел «Приход»: поставка, документы, списания, возвраты, история цен. */
@Composable
fun SupplyHub(vm: AppViewModel) {
    var section by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxWidth()) {
        ScrollableTabRow(selectedTabIndex = section, edgePadding = 8.dp) {
            SUPPLY_SECTIONS.forEachIndexed { i, title ->
                Tab(selected = section == i, onClick = { section = i }, text = { Text(title) })
            }
        }
        when (section) {
            0 -> SupplyForm(vm)
            1 -> SupplyDocumentsList(vm)
            2 -> WriteOffSection(vm)
            3 -> SupplierReturnSection(vm)
            else -> PriceHistorySection(vm)
        }
    }
}

/** Поиск по товарам и выбор одного. Используется в поставке, списании и возврате. */
@Composable
fun ProductPicker(
    products: List<ProductRow>,
    selectedId: Long?,
    onSelect: (ProductRow) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    OutlinedTextField(
        query, { query = it }, label = { Text("Поиск товара") }, singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    val shown = remember(products, query) {
        val q = query.trim()
        products.filter { q.isEmpty() || it.name.contains(q, true) || it.sku.contains(q, true) }.take(40)
    }
    shown.forEach { p ->
        val isSel = selectedId == p.id
        Card(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Row(
                Modifier.padding(10.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, fontWeight = FontWeight.SemiBold)
                    Text("Арт. ${p.sku} · в упак. ${p.piecesPerPack} шт. · остаток ${p.balance} шт.")
                }
                FilterChip(selected = isSel, onClick = { onSelect(p) }, label = { Text(if (isSel) "Выбран" else "Выбрать") })
            }
        }
    }
}

/** Количество кнопками «−» и «+» или с клавиатуры. max — верхняя граница (остаток). */
@Composable
fun QuantityField(label: String, value: String, max: Int? = null, onChange: (String) -> Unit) {
    val n = Quantity.parse(value)
    val tooMany = max != null && n > max
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { onChange(Quantity.step(value, -1, max)) }) { Text("−") }
        OutlinedTextField(
            value = value,
            onValueChange = { onChange(it.filter(Char::isDigit).take(6)) },
            label = { Text(label) },
            singleLine = true,
            isError = tooMany,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(onClick = { onChange(Quantity.step(value, +1, max)) }) { Text("+") }
    }
    if (tooMany) Text("Больше, чем на складе: $max шт.", color = MaterialTheme.colorScheme.error)
}

@Composable
private fun SupplyForm(vm: AppViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val products by vm.products.collectAsState()

    val lines = remember { mutableStateListOf<SupplyLine>() }
    var picked by remember { mutableStateOf<ProductRow?>(null) }
    var packs by remember { mutableStateOf("1") }
    var price by remember { mutableStateOf("") }
    var supplier by remember { mutableStateOf("") }
    var comment by remember { mutableStateOf("") }
    var lastDoc by remember { mutableStateOf<Long?>(null) }
    var showNew by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Подтвердить поставку?") },
            text = {
                Text("Позиций: ${lines.size}, штук: ${lines.sumOf { it.pieces }}.\nИтого: ${kzt(supplyTotal(lines.toList()))}.\nОстатки вырастут сразу.")
            },
            confirmButton = {
                Button(onClick = {
                    confirming = false
                    val snapshot = lines.map { SupplyLineInput(it.productId, it.packs, it.priceKzt) }
                    vm.recordSupplyDocument(supplier, comment, snapshot) { id ->
                        lines.clear()
                        supplier = ""
                        comment = ""
                        lastDoc = id
                    }
                }) { Text("Да, провести") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Назад") } },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Новая поставка", style = MaterialTheme.typography.titleMedium) }

        lastDoc?.let { id ->
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Поставка ${documentNumber(id)} принята", fontWeight = FontWeight.SemiBold)
                        OutlinedButton(onClick = {
                            vm.loadSupplyForPdf(id) { doc, items ->
                                scope.launch {
                                    val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        SupplyPdf.write(context, doc, items)
                                    }
                                    shareFile(context, file)
                                }
                            }
                        }) { Text("Документ о поступлении (PDF)") }
                    }
                }
            }
        }

        item {
            ProductPicker(products, picked?.id) { p ->
                picked = if (picked?.id == p.id) null else p
                packs = "1"
                price = if (picked != null) p.purchasePriceKzt.toString() else ""
            }
        }

        item {
            val sel = picked
            if (sel != null) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(sel.name, fontWeight = FontWeight.SemiBold)
                        QuantityField("Количество упаковок", packs) { packs = it }
                        Text("= ${(packs.toIntOrNull() ?: 0) * sel.piecesPerPack} шт. · в упаковке ${sel.piecesPerPack} шт.")
                        OutlinedTextField(
                            price, { price = it.filter(Char::isDigit) }, label = { Text("Закупочная цена за шт., ₸") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        )
                        Button(onClick = {
                            val n = packs.toIntOrNull() ?: 0
                            val pr = price.toLongOrNull() ?: -1L
                            when {
                                n <= 0 -> vm.notify("Количество должно быть больше нуля")
                                pr < 0 -> vm.notify("Введите цену")
                                else -> {
                                    lines.removeAll { it.productId == sel.id }
                                    lines.add(SupplyLine(sel.id, sel.name, sel.piecesPerPack, n, pr))
                                    picked = null
                                }
                            }
                        }) { Text("Добавить в поставку") }
                    }
                }
            }
        }

        item { HorizontalDivider() }
        item { Text("Позиции поставки: ${lines.size}", fontWeight = FontWeight.SemiBold) }
        items(lines, key = { it.productId }) { line ->
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(10.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(line.name, fontWeight = FontWeight.SemiBold)
                        Text("${line.packs} уп. × ${line.piecesPerPack} = ${line.pieces} шт. × ${kzt(line.priceKzt)}")
                        Text("Сумма: ${kzt(line.lineTotalKzt)}")
                    }
                    TextButton(onClick = { lines.remove(line) }) { Text("Убрать") }
                }
            }
        }
        item {
            Text("Итого: ${kzt(supplyTotal(lines.toList()))}", style = MaterialTheme.typography.titleMedium)
        }
        item {
            OutlinedTextField(supplier, { supplier = it }, label = { Text("Поставщик (необязательно)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        item {
            OutlinedTextField(comment, { comment = it }, label = { Text("Комментарий (необязательно)") }, modifier = Modifier.fillMaxWidth())
        }
        item {
            Button(
                enabled = lines.isNotEmpty(),
                onClick = { confirming = true },
            ) { Text("Подтвердить поставку") }
        }

        item { HorizontalDivider() }
        item {
            OutlinedButton(onClick = { showNew = !showNew }) {
                Text(if (showNew) "Скрыть создание товара" else "Нет товара — создать новый")
            }
        }
        if (showNew) item { NewProductQuickForm(vm) }
    }
}

@Composable
private fun NewProductQuickForm(vm: AppViewModel) {
    var name by remember { mutableStateOf("") }
    var sku by remember { mutableStateOf("") }
    var pieces by remember { mutableStateOf("1") }
    var retail by remember { mutableStateOf("") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Быстрый товар (полная карточка — во вкладке «Товары»)")
            OutlinedTextField(name, { name = it }, label = { Text("Название") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(sku, { sku = it }, label = { Text("Артикул") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                pieces, { pieces = it }, label = { Text("Штук в упаковке") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(
                retail, { retail = it }, label = { Text("Розничная цена, ₸") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Button(onClick = {
                vm.createQuickProduct(name, sku, pieces, retail)
                name = ""; sku = ""; pieces = "1"; retail = ""
            }) { Text("Создать товар") }
        }
    }
}

@Composable
private fun SupplyDocumentsList(vm: AppViewModel) {
    val context = LocalContext.current
    val docs by vm.supplyDocuments.collectAsState()
    var openId by remember { mutableStateOf<Long?>(null) }
    var confirmCancel by remember { mutableStateOf<SupplyDocumentEntity?>(null) }

    confirmCancel?.let { doc ->
        AlertDialog(
            onDismissRequest = { confirmCancel = null },
            title = { Text("Отменить поставку ${documentNumber(doc.id)}?") },
            text = { Text("Остатки вернутся встречным движением. Запись поставки останется в журнале.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.cancelSupplyDocument(doc.id)
                    confirmCancel = null
                }) { Text("Отменить поставку") }
            },
            dismissButton = { TextButton(onClick = { confirmCancel = null }) { Text("Назад") } },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Документы поступления", style = MaterialTheme.typography.titleMedium) }
        if (docs.isEmpty()) item { Text("Поставок пока нет.") }
        items(docs, key = { it.id }) { doc ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${documentNumber(doc.id)} · ${dateTime(doc.createdAtEpochMs)}", fontWeight = FontWeight.SemiBold)
                    Text("Поставщик: ${doc.supplierName.ifBlank { "не указан" }}")
                    Text("Итого: ${kzt(doc.totalKzt)}" + if (doc.cancelled) " · ОТМЕНЕНА" else "")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { openId = if (openId == doc.id) null else doc.id }) {
                            Text(if (openId == doc.id) "Скрыть" else "Состав")
                        }
                        OutlinedButton(onClick = {
                            vm.loadSupplyForPdf(doc.id) { d, items ->
                                val file = SupplyPdf.write(context, d, items)
                                shareFile(context, file)
                            }
                        }) { Text("PDF") }
                        if (!doc.cancelled) {
                            OutlinedButton(onClick = { confirmCancel = doc }) { Text("Отменить") }
                        }
                    }
                    if (openId == doc.id) {
                        val itemsState = remember(doc.id) { vm.observeSupplyItems(doc.id) }
                        val items by itemsState.collectAsState()
                        items.forEach { it: SupplyItemRow ->
                            Text("• ${it.productName}: ${it.pieces} шт. × ${kzt(it.priceKzt)} = ${kzt(it.lineTotalKzt)}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WriteOffSection(vm: AppViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val products by vm.products.collectAsState()
    val rows by vm.writeOffs.collectAsState()

    var picked by remember { mutableStateOf<ProductRow?>(null) }
    var qty by remember { mutableStateOf("1") }
    var reason by remember { mutableStateOf(WRITE_OFF_REASONS.first()) }
    var comment by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<String?>(null) }
    val current = picked?.let { sel -> products.find { it.id == sel.id } }
    val stock = current?.balance ?: 0

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val path = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    PhotoStore.importPhoto(context, uri)
                }
                if (path != null) photo = path else vm.notify("Не удалось открыть фото")
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Списание", style = MaterialTheme.typography.titleMedium) }
        item { ProductPicker(products, picked?.id) { p -> picked = if (picked?.id == p.id) null else p } }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Выбрано: ${current?.name ?: "—"}")
                    if (current != null) Text("На складе: ${current.balance} ${current.unit}")
                    QuantityField("Количество, шт.", qty, max = if (current != null) stock else null) { qty = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WRITE_OFF_REASONS.forEach { r ->
                            FilterChip(selected = reason == r, onClick = { reason = r }, label = { Text(r) })
                        }
                    }
                    OutlinedTextField(comment, { comment = it }, label = { Text("Комментарий") }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { pickPhoto.launch("image/*") }) {
                            Text(if (photo == null) "Добавить фото" else "Фото выбрано — заменить")
                        }
                        if (photo != null) TextButton(onClick = { photo = null }) { Text("Убрать") }
                    }
                    Button(
                        enabled = current != null && Quantity.canWriteOff(Quantity.parse(qty), stock),
                        onClick = {
                            val p = picked
                            if (p != null) {
                                vm.recordWriteOff(p.id, Quantity.parse(qty), reason, comment, photo)
                                picked = null; qty = "1"; comment = ""; photo = null
                            }
                        },
                    ) { Text("Списать") }
                }
            }
        }
        item { HorizontalDivider() }
        item { Text("Журнал списаний", fontWeight = FontWeight.SemiBold) }
        items(rows, key = { it.id }) { w ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${w.productName} · ${w.quantity} шт.", fontWeight = FontWeight.SemiBold)
                        Text("${w.reason} · ${dateTime(w.createdAtEpochMs)}")
                        if (w.comment.isNotBlank()) Text(w.comment)
                    }
                    val path = w.photoPath
                    if (path != null) {
                        val bmp = remember(path) { BitmapFactory.decodeFile(path)?.asImageBitmap() }
                        if (bmp != null) {
                            Image(bmp, contentDescription = "Фото списания", modifier = Modifier.size(64.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SupplierReturnSection(vm: AppViewModel) {
    val products by vm.products.collectAsState()
    val rows by vm.supplierReturns.collectAsState()

    var picked by remember { mutableStateOf<ProductRow?>(null) }
    var qty by remember { mutableStateOf("1") }
    var supplier by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    val current = picked?.let { sel -> products.find { it.id == sel.id } }
    val stock = current?.balance ?: 0

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Возврат поставщику", style = MaterialTheme.typography.titleMedium) }
        item { ProductPicker(products, picked?.id) { p -> picked = if (picked?.id == p.id) null else p } }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Выбрано: ${current?.name ?: "—"}")
                    if (current != null) Text("На складе: ${current.balance} ${current.unit}")
                    QuantityField("Количество, шт.", qty, max = if (current != null) stock else null) { qty = it }
                    OutlinedTextField(supplier, { supplier = it }, label = { Text("Поставщик") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(reason, { reason = it }, label = { Text("Причина") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), modifier = Modifier.fillMaxWidth())
                    Button(
                        enabled = current != null && Quantity.canWriteOff(Quantity.parse(qty), stock),
                        onClick = {
                            val p = picked
                            if (p != null) {
                                vm.recordSupplierReturn(p.id, Quantity.parse(qty), supplier, reason)
                                picked = null; qty = "1"; reason = ""
                            }
                        },
                    ) { Text("Оформить возврат") }
                }
            }
        }
        item { HorizontalDivider() }
        item { Text("Журнал возвратов", fontWeight = FontWeight.SemiBold) }
        items(rows, key = { it.id }) { r ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text("${r.productName} · ${r.quantity} шт.", fontWeight = FontWeight.SemiBold)
                    Text("${r.supplierName.ifBlank { "поставщик не указан" }} · ${dateTime(r.createdAtEpochMs)}")
                    Text("Причина: ${r.reason.ifBlank { "—" }} · на сумму ${kzt(r.amountKzt)}")
                }
            }
        }
    }
}

@Composable
private fun PriceHistorySection(vm: AppViewModel) {
    val rows by vm.priceHistory.collectAsState()
    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("История закупочных цен", style = MaterialTheme.typography.titleMedium) }
        if (rows.isEmpty()) item { Text("Изменений цены пока не было.") }
        items(rows, key = { it.id }) { h ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text(h.productName, fontWeight = FontWeight.SemiBold)
                    Text("${kzt(h.oldPriceKzt)} → ${kzt(h.priceKzt)}")
                    Text("${dateTime(h.changedAtEpochMs)} · поставка ${documentNumber(h.documentId)}")
                }
            }
        }
    }
}
