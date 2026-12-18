package kz.autostock.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kz.autostock.data.PhotoStore
import kz.autostock.data.ProductRow
import kz.autostock.domain.SortMode
import kz.autostock.domain.UNITS

@Composable
fun ProductsTab(vm: AppViewModel) {
    var openId by remember { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf<ProductInput?>(null) }
    val form = editing
    val id = openId
    when {
        form != null -> ProductFormScreen(vm, form, onBack = { editing = null })
        id != null -> ProductCard(vm, id, onBack = { openId = null }, onOpen = { openId = it }, onEdit = { editing = it })
        else -> ProductList(vm, onOpen = { openId = it }, onNew = { editing = ProductInput() })
    }
}

@Composable
private fun ProductList(vm: AppViewModel, onOpen: (Long) -> Unit, onNew: () -> Unit) {
    val visible by vm.visibleProducts.collectAsState()
    val filter by vm.filter.collectAsState()
    val categories by vm.categories.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            OutlinedTextField(
                value = filter.query,
                onValueChange = { q -> vm.updateFilter { it.copy(query = q) } },
                label = { Text("Поиск: название, артикул, штрихкод, Ø, место, поставщик") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = !filter.archived,
                        onClick = { vm.updateFilter { it.copy(archived = false) } },
                        label = { Text("Активные") },
                    )
                }
                item {
                    FilterChip(
                        selected = filter.archived,
                        onClick = { vm.updateFilter { it.copy(archived = true) } },
                        label = { Text("Архив") },
                    )
                }
                item {
                    FilterChip(
                        selected = filter.lowOnly,
                        onClick = { vm.updateFilter { it.copy(lowOnly = !it.lowOnly) } },
                        label = { Text("Мало на складе") },
                    )
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = filter.category == null,
                        onClick = { vm.updateFilter { it.copy(category = null) } },
                        label = { Text("Все категории") },
                    )
                }
                items(categories) { c ->
                    FilterChip(
                        selected = filter.category == c,
                        onClick = { vm.updateFilter { it.copy(category = if (it.category == c) null else c) } },
                        label = { Text(c) },
                    )
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(SortMode.entries) { mode ->
                    FilterChip(
                        selected = filter.sort == mode,
                        onClick = { vm.updateFilter { it.copy(sort = mode) } },
                        label = { Text(mode.label) },
                    )
                }
            }
        }
        item { Button(onClick = onNew) { Text("Новый товар") } }
        if (visible.isEmpty()) item { Text("Ничего не найдено") }
        items(visible, key = { it.id }) { p ->
            Card(Modifier.fillMaxWidth().clickable { onOpen(p.id) }) {
                Column(Modifier.padding(12.dp)) {
                    Text(p.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        listOfNotNull(
                            "Арт. ${p.sku}",
                            p.category.ifBlank { null },
                            p.diameterMm?.let { "Ø $it мм" },
                            p.variantLabel.ifBlank { null },
                        ).joinToString(" · ")
                    )
                    Text("Остаток: ${p.balance} ${p.unit} · Розница: ${kzt(p.retailPriceKzt)}")
                    if (p.balance <= p.minStock) {
                        Text("Мало на складе", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProductCard(
    vm: AppViewModel,
    id: Long,
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
    onEdit: (ProductInput) -> Unit,
) {
    val all by vm.allProducts.collectAsState()
    val p = all.find { it.id == id }
    var showWriteOff by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextButton(onClick = onBack) { Text("← К списку") }
        if (p == null) {
            Text("Товар не найден")
        } else {
            val photos = p.photoPaths.split("\n").filter { it.isNotBlank() }
            if (photos.isNotEmpty()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    photos.forEach { path ->
                        PhotoStore.loadPhoto(path)?.let { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = p.name,
                                modifier = Modifier.size(160.dp),
                            )
                        }
                    }
                }
            }
            Text(p.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (p.archived) Text("В архиве", color = MaterialTheme.colorScheme.error)
            InfoLine("Артикул", p.sku)
            InfoLine("Категория", p.category)
            InfoLine("Диаметр", p.diameterMm?.let { "$it мм" }.orEmpty())
            InfoLine("Вариант", p.variantLabel)
            InfoLine("Группа вариантов", p.family.orEmpty())
            InfoLine("Характеристики", p.specs)
            InfoLine("Остаток", "${p.balance} ${p.unit}")
            InfoLine("В упаковке", "${p.piecesPerPack} шт.")
            InfoLine("Закупочная цена (за шт.)", kzt(p.purchasePriceKzt))
            InfoLine("Розничная цена", kzt(p.retailPriceKzt))
            InfoLine("Минимальный остаток", "${p.minStock} ${p.unit}")
            InfoLine("Место хранения", p.storageLocation)
            InfoLine("Поставщик", p.supplierName)
            InfoLine("Последнее поступление", p.lastSupplyAtEpochMs?.let { dateTime(it) }.orEmpty())
            InfoLine("Примечание", p.note)

            val siblings = all.filter { p.family != null && it.family == p.family && it.id != p.id }
            if (siblings.isNotEmpty()) {
                Text("Другие варианты:", fontWeight = FontWeight.SemiBold)
                siblings.forEach { s ->
                    TextButton(onClick = { onOpen(s.id) }) {
                        Text("${s.variantLabel.ifBlank { s.name }}: ${s.balance} ${s.unit}")
                    }
                }
            }

            p.barcode?.let { code ->
                Text("Штрихкод: $code")
                code128Bitmap(code)?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Штрихкод $code",
                        modifier = Modifier.fillMaxWidth().height(100.dp),
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onEdit(p.toInput()) }) { Text("Редактировать") }
                OutlinedButton(onClick = { vm.duplicate(p.id, onOpen) }) { Text("Дублировать") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showWriteOff = true }, enabled = !p.archived) { Text("Списать") }
                OutlinedButton(onClick = { vm.setArchived(p.id, !p.archived) }) {
                    Text(if (p.archived) "Вернуть из архива" else "В архив")
                }
            }

            if (showWriteOff) {
                WriteOffDialog(
                    product = p,
                    onDismiss = { showWriteOff = false },
                    onConfirm = { qty, reason ->
                        vm.recordWriteOff(p.id, qty, reason)
                        showWriteOff = false
                    },
                )
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    if (value.isNotBlank()) Text("$label: $value")
}

@Composable
private fun ProductFormScreen(vm: AppViewModel, initial: ProductInput, onBack: () -> Unit) {
    val context = LocalContext.current
    var form by remember { mutableStateOf(initial) }

    val pickPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(5)) { uris ->
        val room = (5 - form.photoPaths.size).coerceAtLeast(0)
        val added = uris.take(room).mapNotNull { PhotoStore.importPhoto(context, it) }
        form = form.copy(photoPaths = form.photoPaths + added)
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextButton(onClick = onBack) { Text("← Отмена") }
        Text(if (form.id == 0L) "Новый товар" else "Редактирование", style = MaterialTheme.typography.titleMedium)

        Text("Фото (до 5)", fontWeight = FontWeight.SemiBold)
        if (form.photoPaths.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                form.photoPaths.forEach { path ->
                    Column {
                        PhotoStore.loadPhoto(path)?.let { bmp ->
                            Image(bitmap = bmp.asImageBitmap(), contentDescription = null, modifier = Modifier.size(96.dp))
                        }
                        TextButton(onClick = { form = form.copy(photoPaths = form.photoPaths - path) }) {
                            Text("Удалить")
                        }
                    }
                }
            }
        }
        if (form.photoPaths.size < 5) {
            OutlinedButton(onClick = {
                pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { Text("Добавить фото") }
        }

        Field("Название", form.name) { form = form.copy(name = it) }
        Field("Артикул", form.sku) { form = form.copy(sku = it) }
        Field("Категория", form.category) { form = form.copy(category = it) }
        Field("Диаметр, мм (необязательно)", form.diameterMm, number = true) { form = form.copy(diameterMm = it) }
        Field("Вариант (например, «Ø25»)", form.variantLabel) { form = form.copy(variantLabel = it) }
        Field("Группа вариантов (одинаковая для всех вариантов)", form.family) { form = form.copy(family = it) }

        Text("Единица учёта", fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UNITS.forEach { u ->
                FilterChip(selected = form.unit == u, onClick = { form = form.copy(unit = u) }, label = { Text(u) })
            }
        }

        Field("Штук в упаковке", form.piecesPerPack, number = true) { form = form.copy(piecesPerPack = it) }
        Field("Закупочная цена за шт., ₸", form.purchasePrice, number = true) { form = form.copy(purchasePrice = it) }
        Field("Розничная цена, ₸", form.retailPrice, number = true) { form = form.copy(retailPrice = it) }
        Field("Минимальный остаток, шт.", form.minStock, number = true) { form = form.copy(minStock = it) }

        Text("Скидка на товар", fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("NONE" to "Нет", "PERCENT" to "Процент", "AMOUNT" to "Сумма").forEach { (code, label) ->
                FilterChip(
                    selected = form.discountKind == code,
                    onClick = { form = form.copy(discountKind = code) },
                    label = { Text(label) },
                )
            }
        }
        if (form.discountKind != "NONE") {
            Field(
                if (form.discountKind == "PERCENT") "Скидка, %" else "Скидка за штуку, ₸",
                form.discountValue, number = true,
            ) { form = form.copy(discountValue = it) }
            Field("Действует до (дд.мм.гггг), пусто — бессрочно", form.discountUntil) { form = form.copy(discountUntil = it) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = form.discountOn, onCheckedChange = { form = form.copy(discountOn = it) })
                Text(if (form.discountOn) "Скидка включена" else "Скидка выключена (временно)")
            }
        }

        Field("Штрихкод", form.barcode) { form = form.copy(barcode = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                GmsBarcodeScanning.getClient(context).startScan()
                    .addOnSuccessListener { code -> form = form.copy(barcode = code.rawValue.orEmpty()) }
                    .addOnFailureListener { e -> vm.notify("Сканер недоступен: ${e.message}") }
            }) { Text("Сканировать") }
            OutlinedButton(onClick = {
                vm.requestInternalBarcode { code -> form = form.copy(barcode = code) }
            }) { Text("Создать внутренний") }
        }

        Field("Место хранения (например, A-03-02)", form.storageLocation) { form = form.copy(storageLocation = it) }
        Field("Поставщик (необязательно)", form.supplierName) { form = form.copy(supplierName = it) }
        Field("Характеристики", form.specs, multiline = true) { form = form.copy(specs = it) }
        Field("Примечание", form.note, multiline = true) { form = form.copy(note = it) }

        Button(onClick = { vm.saveProduct(form, onSaved = onBack) }) { Text("Сохранить") }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    number: Boolean = false,
    multiline: Boolean = false,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = !multiline,
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (number) KeyboardType.Number else KeyboardType.Text,
            // «Далее» на клавиатуре переводит фокус в следующее поле формы.
            imeAction = if (multiline) ImeAction.Default else ImeAction.Next,
        ),
    )
}

@Composable
private fun WriteOffDialog(product: ProductRow, onDismiss: () -> Unit, onConfirm: (Int, String) -> Unit) {
    var qty by remember { mutableStateOf("1") }
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Списание: ${product.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("На складе: ${product.balance} ${product.unit}")
                OutlinedTextField(
                    qty, { qty = it }, label = { Text("Количество") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(reason, { reason = it }, label = { Text("Причина") }, singleLine = true)
            }
        },
        confirmButton = { Button(onClick = { onConfirm(qty.toIntOrNull() ?: 0, reason) }) { Text("Списать") } },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
