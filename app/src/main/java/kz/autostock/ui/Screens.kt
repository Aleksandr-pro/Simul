package kz.autostock.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import kz.autostock.data.MovementRow
import kz.autostock.data.ProductRow

private val TABS = listOf("Главная", "Товары", "Приход", "Продажа", "История")

@Composable
fun AutoStockRoot(vm: AppViewModel) {
    var tab by remember { mutableStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsState()

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { inner ->
        Column(Modifier.padding(inner).fillMaxWidth()) {
            TabRow(selectedTabIndex = tab) {
                TABS.forEachIndexed { i, title ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
                }
            }
            when (tab) {
                0 -> HomeScreen(vm)
                1 -> ProductsScreen(vm)
                2 -> SupplyScreen(vm)
                3 -> SaleScreen(vm)
                else -> HistoryScreen(vm)
            }
        }
    }
}

@Composable
private fun HomeScreen(vm: AppViewModel) {
    val units by vm.totalUnits.collectAsState()
    val sales by vm.todaySales.collectAsState()
    val low by vm.lowStock.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("Склад AutoStock", style = MaterialTheme.typography.headlineSmall) }
        item { StatCard("Всего единиц товара", "$units шт.") }
        item { StatCard("Продаж сегодня", "${sales.count}") }
        item { StatCard("Выручка сегодня", kzt(sales.revenueKzt)) }
        item { StatCard("Мало на складе", "${low.size}") }
        if (low.isNotEmpty()) {
            item { Text("Заканчивается:", fontWeight = FontWeight.SemiBold) }
            items(low, key = { it.id }) { p ->
                Text("• ${p.name}: ${p.balance} шт. (минимум ${p.minStock})")
            }
        }
    }
}

@Composable
private fun StatCard(title: String, value: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ProductsScreen(vm: AppViewModel) {
    val products by vm.products.collectAsState()
    var query by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var writeOff by remember { mutableStateOf<ProductRow?>(null) }

    val filtered = products.filter {
        query.isBlank() || it.name.contains(query, true) || it.sku.contains(query, true) ||
            it.category.contains(query, true) || (it.diameterMm?.toString() == query.trim())
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Поиск по названию, артикулу, диаметру") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item { Button(onClick = { showAdd = true }) { Text("Новый товар") } }
        items(filtered, key = { it.id }) { p ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(p.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Арт. ${p.sku} · ${p.category}" +
                            (p.diameterMm?.let { " · Ø $it мм" } ?: "")
                    )
                    Text("Остаток: ${p.balance} шт. · Розница: ${kzt(p.retailPriceKzt)}")
                    if (p.balance <= p.minStock) {
                        Text("Мало на складе", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { writeOff = p }) { Text("Списать") }
                }
            }
        }
    }

    if (showAdd) AddProductDialog(
        onDismiss = { showAdd = false },
        onSave = { name, sku, category, diameter, pieces, purchase, retail, min ->
            vm.addProduct(name, sku, category, diameter, pieces, purchase, retail, min)
            showAdd = false
        },
    )

    writeOff?.let { product ->
        WriteOffDialog(
            product = product,
            onDismiss = { writeOff = null },
            onConfirm = { qty, reason ->
                vm.recordWriteOff(product.id, qty, reason)
                writeOff = null
            },
        )
    }
}

@Composable
private fun AddProductDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, Int?, Int, Long, Long, Int) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var sku by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var diameter by remember { mutableStateOf("") }
    var pieces by remember { mutableStateOf("1") }
    var purchase by remember { mutableStateOf("") }
    var retail by remember { mutableStateOf("") }
    var minStock by remember { mutableStateOf("0") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новый товар") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Название") }, singleLine = true)
                OutlinedTextField(sku, { sku = it }, label = { Text("Артикул") }, singleLine = true)
                OutlinedTextField(category, { category = it }, label = { Text("Категория") }, singleLine = true)
                OutlinedTextField(
                    diameter, { diameter = it }, label = { Text("Диаметр, мм (необязательно)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    pieces, { pieces = it }, label = { Text("Штук в упаковке") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    purchase, { purchase = it }, label = { Text("Закупочная цена, ₸") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    retail, { retail = it }, label = { Text("Розничная цена, ₸") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    minStock, { minStock = it }, label = { Text("Минимальный остаток, шт.") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    name, sku, category, diameter.toIntOrNull(), pieces.toIntOrNull() ?: 1,
                    purchase.toLongOrNull() ?: 0L, retail.toLongOrNull() ?: 0L, minStock.toIntOrNull() ?: 0,
                )
            }) { Text("Сохранить") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Отмена") } },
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
                Text("На складе: ${product.balance} шт.")
                OutlinedTextField(
                    qty, { qty = it }, label = { Text("Количество, шт.") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(reason, { reason = it }, label = { Text("Причина") }, singleLine = true)
            }
        },
        confirmButton = { Button(onClick = { onConfirm(qty.toIntOrNull() ?: 0, reason) }) { Text("Списать") } },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun SupplyScreen(vm: AppViewModel) {
    val products by vm.products.collectAsState()
    var selected by remember { mutableStateOf<ProductRow?>(null) }
    var packs by remember { mutableStateOf("1") }
    var price by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Приход товара", style = MaterialTheme.typography.titleMedium) }
        item { Text("Выберите товар:") }
        items(products, key = { it.id }) { p ->
            val isSelected = selected?.id == p.id
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(12.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontWeight = FontWeight.SemiBold)
                        Text("В упаковке ${p.piecesPerPack} шт. · на складе ${p.balance} шт.")
                    }
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            selected = if (isSelected) null else p
                            price = if (isSelected) "" else p.purchasePriceKzt.toString()
                        },
                        label = { Text(if (isSelected) "Выбрано" else "Выбрать") },
                    )
                }
            }
        }
        item {
            val sel = selected
            if (sel != null) {
                HorizontalDivider()
                Text("Поставка: ${sel.name}", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    packs, { packs = it }, label = { Text("Количество упаковок") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Text("= ${(packs.toIntOrNull() ?: 0) * sel.piecesPerPack} шт.")
                OutlinedTextField(
                    price, { price = it }, label = { Text("Закупочная цена за шт., ₸") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    vm.recordSupply(sel.id, packs.toIntOrNull() ?: 0, price.toLongOrNull() ?: 0L)
                    selected = null
                    packs = "1"
                    price = ""
                }) { Text("Принять поставку") }
            }
        }
    }
}

@Composable
private fun SaleScreen(vm: AppViewModel) {
    val products by vm.products.collectAsState()
    val cart by vm.cart.collectAsState()
    var query by remember { mutableStateOf("") }
    var payment by remember { mutableStateOf(PAYMENT_METHODS.first()) }
    val total = cart.sumOf { it.lineTotalKzt }

    val filtered = products.filter {
        query.isBlank() || it.name.contains(query, true) || it.sku.contains(query, true)
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text("Поиск товара") }, modifier = Modifier.fillMaxWidth(),
            )
        }
        items(filtered, key = { it.id }) { p ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(p.name)
                    Text("${kzt(p.retailPriceKzt)} · на складе ${p.balance} шт.")
                }
                Button(
                    onClick = { vm.addToCart(p) },
                    enabled = p.balance > (cart.find { it.productId == p.id }?.quantity ?: 0),
                ) { Text("+ В чек") }
            }
        }
        item { HorizontalDivider() }
        item { Text("Чек", style = MaterialTheme.typography.titleMedium) }
        if (cart.isEmpty()) item { Text("Корзина пуста") }
        items(cart, key = { it.productId }) { line ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(line.name, fontWeight = FontWeight.SemiBold)
                    Text("${kzt(line.unitPriceKzt)} × ${line.quantity} · скидка ${line.discountPercent}%")
                    Text("Сумма: ${kzt(line.lineTotalKzt)}", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.changeQuantity(line.productId, -1) }) { Text("−") }
                        OutlinedButton(onClick = { vm.changeQuantity(line.productId, 1) }) { Text("+") }
                        OutlinedButton(onClick = { vm.setDiscount(line.productId, line.discountPercent - 5) }) { Text("−5%") }
                        OutlinedButton(onClick = { vm.setDiscount(line.productId, line.discountPercent + 5) }) { Text("+5%") }
                    }
                }
            }
        }
        if (cart.isNotEmpty()) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PAYMENT_METHODS.forEach { m ->
                        FilterChip(selected = payment == m, onClick = { payment = m }, label = { Text(m) })
                    }
                }
            }
            item { Text("Итого: ${kzt(total)}", style = MaterialTheme.typography.titleLarge) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.checkout(payment) }) { Text("Оформить продажу") }
                    OutlinedButton(onClick = { vm.clearCart() }) { Text("Очистить") }
                }
            }
        }
    }
}

@Composable
private fun HistoryScreen(vm: AppViewModel) {
    val rows by vm.movements.collectAsState()
    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("История операций", style = MaterialTheme.typography.titleMedium) }
        item { Text("Записи не удаляются. Ошибки исправляются встречными движениями.") }
        items(rows, key = { it.id }) { r -> MovementCard(r, onCancel = { vm.cancelSupply(r.id) }) }
    }
}

@Composable
private fun MovementCard(r: MovementRow, onCancel: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(movementTitle(r.type), fontWeight = FontWeight.SemiBold)
                Text(if (r.delta > 0) "+${r.delta}" else "${r.delta}", fontWeight = FontWeight.Bold)
            }
            Text(r.productName)
            Text(dateTime(r.createdAtEpochMs))
            if (r.comment.isNotBlank()) Text(r.comment, style = MaterialTheme.typography.bodySmall)
            if (r.type == "SUPPLY") TextButton(onClick = onCancel) { Text("Отменить поставку") }
        }
    }
}
