package kz.autostock.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kz.autostock.data.CartDraftEntity
import kz.autostock.data.DebtPaymentEntity
import kz.autostock.data.ReceiptPdf
import kz.autostock.data.SaleItemRow
import kz.autostock.data.SaleSummaryRow
import kz.autostock.domain.PaymentMethod
import kz.autostock.domain.Quantity
import kz.autostock.domain.checkDiscountOff
import kz.autostock.domain.documentNumber
import kz.autostock.domain.returnAmount
import kz.autostock.domain.returnable

private val SALE_SECTIONS = listOf("Продажа", "Чеки", "Долги", "Возвраты")

private fun paymentLabel(code: String): String = PaymentMethod.values().find { it.name == code }?.label ?: code

/** Раздел «Продажа»: корзина, чеки, долги, возвраты. */
@Composable
fun SaleHub(vm: AppViewModel) {
    var section by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxWidth()) {
        ScrollableTabRow(selectedTabIndex = section, edgePadding = 8.dp) {
            SALE_SECTIONS.forEachIndexed { i, title ->
                Tab(selected = section == i, onClick = { section = i }, text = { Text(title) })
            }
        }
        when (section) {
            0 -> SaleCart(vm)
            1 -> ReceiptsList(vm)
            2 -> DebtsList(vm)
            else -> ReturnsSection(vm)
        }
    }
}

@Composable
private fun SaleCart(vm: AppViewModel) {
    val products by vm.products.collectAsState()
    val cart by vm.cart.collectAsState()
    val drafts by vm.drafts.collectAsState()
    var query by remember { mutableStateOf("") }
    var payment by remember { mutableStateOf(PaymentMethod.CASH) }
    var customerName by remember { mutableStateOf("") }
    var customerPhone by remember { mutableStateOf("") }
    var paidText by remember { mutableStateOf("") }
    var checkPct by remember { mutableStateOf("") }
    var checkAmt by remember { mutableStateOf("") }
    var comment by remember { mutableStateOf("") }
    var draftTitle by remember { mutableStateOf("") }
    var lastSaleId by remember { mutableStateOf<Long?>(null) }
    var receiptId by remember { mutableStateOf<Long?>(null) }

    val sumLines = cart.sumOf { it.lineTotalKzt }
    val checkOff = checkDiscountOff(sumLines, checkPct.toIntOrNull() ?: 0, checkAmt.toLongOrNull() ?: 0L)
    val total = sumLines - checkOff
    val paid = if (paidText.isBlank()) total else (paidText.toLongOrNull() ?: 0L)
    val debt = (total - paid).coerceAtLeast(0L)
    val hasCustomer = customerName.isNotBlank() || customerPhone.isNotBlank()
    val canSell = cart.isNotEmpty() && paid >= 0 && paid <= total && (debt == 0L || hasCustomer)
    val byId = products.associateBy { it.id }
    val filtered = products.filter {
        query.isBlank() || it.name.contains(query, true) || it.sku.contains(query, true)
    }.take(30)

    receiptId?.let { id -> ReceiptDialog(vm, id) { receiptId = null } }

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
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(p.name)
                    Text("${kzt(p.retailPriceKzt)} · на складе ${p.balance} ${p.unit}")
                }
                Button(
                    onClick = { vm.addToCart(p) },
                    enabled = p.balance > (cart.find { it.productId == p.id }?.quantity ?: 0),
                ) { Text("+ В чек") }
            }
        }

        item { HorizontalDivider() }
        item { Text("Чек", style = MaterialTheme.typography.titleMedium) }
        if (cart.isEmpty()) item { Text("Корзина пуста. Выберите товар выше.") }
        items(cart, key = { it.productId }) { line ->
            val balance = byId[line.productId]?.balance ?: 0
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(line.name, fontWeight = FontWeight.SemiBold)
                    val off = when {
                        line.discountPercent > 0 -> "скидка ${line.discountPercent}%"
                        line.discountPerUnitKzt > 0 -> "скидка ${kzt(line.discountPerUnitKzt)} за шт."
                        else -> "без скидки"
                    }
                    Text("${kzt(line.unitPriceKzt)} × ${line.quantity} · $off")
                    Text("Сумма: ${kzt(line.lineTotalKzt)}", fontWeight = FontWeight.SemiBold)
                    if (line.quantity > balance) {
                        Text("Не хватает: на складе $balance шт.", color = MaterialTheme.colorScheme.error)
                    }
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
            item { Text("Скидка на весь чек", fontWeight = FontWeight.SemiBold) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        checkPct, { checkPct = it.filter(Char::isDigit).take(3) },
                        label = { Text("%") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        checkAmt, { checkAmt = it.filter(Char::isDigit).take(9) },
                        label = { Text("или сумма, ₸") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item { Text("Покупатель (нужен для продажи в долг)", fontWeight = FontWeight.SemiBold) }
            item {
                OutlinedTextField(
                    customerName, { customerName = it }, label = { Text("Имя") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                OutlinedTextField(
                    customerPhone, { customerPhone = it }, label = { Text("Телефон") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item { Text("Способ оплаты", fontWeight = FontWeight.SemiBold) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    PaymentMethod.values().forEach { m ->
                        FilterChip(selected = payment == m, onClick = { payment = m }, label = { Text(m.label) })
                    }
                }
            }
            item {
                OutlinedTextField(
                    comment, { comment = it }, label = { Text("Комментарий к чеку") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                OutlinedTextField(
                    paidText, { paidText = it.filter(Char::isDigit).take(9) },
                    label = { Text("Получено, ₸ (пусто — полностью)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Text(
                    "Итого: ${kzt(total)}" + if (checkOff > 0) " (скидка на чек ${kzt(checkOff)})" else "",
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            item {
                if (paid > total) {
                    Text("Оплата больше суммы чека", color = MaterialTheme.colorScheme.error)
                } else if (debt > 0) {
                    val hint = if (hasCustomer) "" else " — укажите покупателя"
                    Text("В долг: ${kzt(debt)}$hint", color = MaterialTheme.colorScheme.error)
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = canSell,
                        onClick = {
                            vm.checkout(
                                payment = payment,
                                customerName = customerName,
                                customerPhone = customerPhone,
                                paidKzt = if (paidText.isBlank()) null else paid,
                                checkPercent = checkPct.toIntOrNull() ?: 0,
                                checkAmountKzt = checkAmt.toLongOrNull() ?: 0L,
                                comment = comment,
                            ) { id ->
                                lastSaleId = id
                                comment = ""
                                paidText = ""; checkPct = ""; checkAmt = ""
                                customerName = ""; customerPhone = ""
                            }
                        },
                    ) { Text("Оформить продажу") }
                    OutlinedButton(onClick = { vm.clearCart() }) { Text("Очистить") }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    OutlinedTextField(
                        draftTitle, { draftTitle = it }, label = { Text("Название черновика") }, singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = { vm.saveDraft(draftTitle); draftTitle = "" }) { Text("В черновик") }
                }
            }
        }

        lastSaleId?.let { id ->
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Чек ${documentNumber(id)} оформлен", fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { receiptId = id }) { Text("Открыть чек") }
                            TextButton(onClick = { lastSaleId = null }) { Text("Закрыть") }
                        }
                    }
                }
            }
        }

        if (drafts.isNotEmpty()) {
            item { HorizontalDivider() }
            item { Text("Черновики", style = MaterialTheme.typography.titleMedium) }
            items(drafts, key = { it.id }) { d: CartDraftEntity ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(d.title, fontWeight = FontWeight.SemiBold)
                        Text(dateTime(d.createdAtEpochMs))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.openDraft(d.id) }) { Text("Открыть") }
                            TextButton(onClick = { vm.deleteDraft(d.id) }) { Text("Удалить") }
                        }
                    }
                }
            }
        }
    }
}

private data class ReceiptData(
    val sale: SaleSummaryRow,
    val items: List<SaleItemRow>,
    val repayments: List<DebtPaymentEntity>,
)

@Composable
private fun ReceiptDialog(vm: AppViewModel, saleId: Long, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<ReceiptData?>(null) }
    LaunchedEffect(saleId) {
        vm.loadReceipt(saleId) { s, i, r -> data = ReceiptData(s, i, r) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Чек ${documentNumber(saleId)}") },
        text = {
            val d = data
            if (d == null) {
                Text("Загрузка…")
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(dateTime(d.sale.createdAtEpochMs))
                    val who = listOf(d.sale.customerName, d.sale.customerPhone).filter { it.isNotBlank() }.joinToString(" ")
                    if (who.isNotEmpty()) Text("Покупатель: $who")
                    Text("Оплата: ${paymentLabel(d.sale.paymentMethod)}")
                    HorizontalDivider()
                    d.items.forEach { row ->
                        val ret = if (row.returnedQty > 0) " (возвращено ${row.returnedQty})" else ""
                        Text("• ${row.productName}: ${row.quantity} × ${kzt(row.unitPriceKzt)} = ${kzt(row.lineTotalKzt)}$ret")
                    }
                    HorizontalDivider()
                    if (d.sale.discountKzt > 0) Text("Скидка: ${kzt(d.sale.discountKzt)}")
                    Text("Итого: ${kzt(d.sale.totalKzt)}", fontWeight = FontWeight.SemiBold)
                    if (d.sale.returnedKzt > 0) Text("Возвраты: −${kzt(d.sale.returnedKzt)}")
                    Text("Оплачено: ${kzt(d.sale.paidKzt)}")
                    d.repayments.forEach { Text("Погашение ${kzt(it.amountKzt)} · ${dateTime(it.createdAtEpochMs)}") }
                    if (d.sale.debtKzt > 0) {
                        Text("Долг: ${kzt(d.sale.debtKzt)}", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            OutlinedButton(onClick = {
                val s = data
                if (s != null) {
                    scope.launch {
                        val file = withContext(Dispatchers.IO) {
                            ReceiptPdf.write(context, s.sale, s.items, s.repayments)
                        }
                        shareFile(context, file)
                    }
                }
            }) { Text("PDF") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

@Composable
private fun ReceiptsList(vm: AppViewModel) {
    val sales by vm.sales.collectAsState()
    var openId by remember { mutableStateOf<Long?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Чеки", style = MaterialTheme.typography.titleMedium) }
        item { Text("Просмотр и повторная выдача PDF. Чеки — не отчёт.") }
        if (sales.isEmpty()) item { Text("Продаж пока нет.") }
        items(sales, key = { it.id }) { s ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${documentNumber(s.id)} · ${dateTime(s.createdAtEpochMs)}", fontWeight = FontWeight.SemiBold)
                    val who = listOf(s.customerName, s.customerPhone).filter { it.isNotBlank() }.joinToString(" ")
                    if (who.isNotEmpty()) Text(who)
                    Text("${kzt(s.totalKzt)} · ${paymentLabel(s.paymentMethod)}" +
                        if (s.returnedKzt > 0) " · возвраты ${kzt(s.returnedKzt)}" else "")
                    if (s.debtKzt > 0) Text("Долг ${kzt(s.debtKzt)}", color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = { openId = s.id }) { Text("Открыть чек") }
                }
            }
        }
    }
    openId?.let { id -> ReceiptDialog(vm, id) { openId = null } }
}

@Composable
private fun DebtsList(vm: AppViewModel) {
    val sales by vm.sales.collectAsState()
    val debts = sales.filter { it.debtKzt > 0 }
    var payFor by remember { mutableStateOf<SaleSummaryRow?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Долги покупателей", style = MaterialTheme.typography.titleMedium) }
        item { Text("Всего в долг: ${kzt(debts.sumOf { it.debtKzt })}", fontWeight = FontWeight.SemiBold) }
        if (debts.isEmpty()) item { Text("Долгов нет.") }
        items(debts, key = { it.id }) { s ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val who = listOf(s.customerName, s.customerPhone).filter { it.isNotBlank() }.joinToString(" ")
                    Text("${documentNumber(s.id)} · ${who.ifBlank { "покупатель не указан" }}", fontWeight = FontWeight.SemiBold)
                    Text("Долг: ${kzt(s.debtKzt)} из ${kzt(s.netKzt)} · погашено ${kzt(s.repaidKzt)}")
                    Text(dateTime(s.createdAtEpochMs))
                    Button(onClick = { payFor = s }) { Text("Принять оплату") }
                }
            }
        }
    }
    payFor?.let { s -> RepayDialog(vm, s) { payFor = null } }
}

@Composable
private fun RepayDialog(vm: AppViewModel, s: SaleSummaryRow, onDismiss: () -> Unit) {
    var amount by remember { mutableStateOf(s.debtKzt.toString()) }
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Погасить долг") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Долг по чеку: ${kzt(s.debtKzt)}")
                OutlinedTextField(
                    amount, { amount = it.filter(Char::isDigit).take(9) },
                    label = { Text("Сумма, ₸") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    PaymentMethod.values().forEach { m ->
                        FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m.label) })
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                vm.recordDebtPayment(s.id, amount.toLongOrNull() ?: 0L, method)
                onDismiss()
            }) { Text("Принять") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun ReturnsSection(vm: AppViewModel) {
    val sales by vm.sales.collectAsState()
    val returns by vm.saleReturns.collectAsState()
    var openSale by remember { mutableStateOf<Long?>(null) }
    var saleItems by remember { mutableStateOf<List<SaleItemRow>>(emptyList()) }
    var picked by remember { mutableStateOf<SaleItemRow?>(null) }
    var qty by remember { mutableStateOf("1") }
    var reason by remember { mutableStateOf("") }
    var toStock by remember { mutableStateOf(true) }

    // Перечитываем позиции после каждого возврата.
    LaunchedEffect(openSale, returns) {
        openSale?.let { id -> vm.loadSaleItems(id) { saleItems = it } }
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Возврат от покупателя", style = MaterialTheme.typography.titleMedium) }
        item { Text("Выберите продажу, затем товар. Товар можно вернуть на склад или списать.") }
        items(sales.take(50), key = { it.id }) { s ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${documentNumber(s.id)} · ${dateTime(s.createdAtEpochMs)} · ${kzt(s.netKzt)}", fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = {
                        if (openSale == s.id) {
                            openSale = null
                        } else {
                            openSale = s.id
                            picked = null
                        }
                    }) { Text(if (openSale == s.id) "Скрыть" else "Оформить возврат") }
                    if (openSale == s.id) {
                        saleItems.forEach { row ->
                            val left = returnable(row.quantity, row.returnedQty)
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(row.productName)
                                    Text("продано ${row.quantity} шт., возвращено ${row.returnedQty} шт.")
                                }
                                if (left > 0) {
                                    OutlinedButton(onClick = { picked = row; qty = "1"; reason = "" }) { Text("Вернуть") }
                                }
                            }
                        }
                        picked?.let { p ->
                            val left = returnable(p.quantity, p.returnedQty)
                            val q = Quantity.parse(qty)
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Возврат: ${p.productName}", fontWeight = FontWeight.SemiBold)
                                    QuantityField("Количество, шт.", qty, max = left) { qty = it }
                                    OutlinedTextField(
                                        reason, { reason = it }, label = { Text("Причина возврата") }, singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilterChip(selected = toStock, onClick = { toStock = true }, label = { Text("На склад") })
                                        FilterChip(selected = !toStock, onClick = { toStock = false }, label = { Text("Списать") })
                                    }
                                    val sum = if (q in 1..p.quantity) returnAmount(p.lineTotalKzt, p.quantity, q) else 0L
                                    Text("Сумма возврата: ${kzt(sum)}")
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            enabled = Quantity.canWriteOff(q, left) && reason.isNotBlank(),
                                            onClick = {
                                                vm.recordSaleReturn(p.id, q, reason, toStock)
                                                picked = null
                                            },
                                        ) { Text("Оформить возврат") }
                                        TextButton(onClick = { picked = null }) { Text("Отмена") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { HorizontalDivider() }
        item { Text("Журнал возвратов", fontWeight = FontWeight.SemiBold) }
        if (returns.isEmpty()) item { Text("Возвратов пока нет.") }
        items(returns, key = { it.id }) { r ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text("${r.productName} · ${r.quantity} шт. · ${kzt(r.amountKzt)}", fontWeight = FontWeight.SemiBold)
                    Text("${documentNumber(r.saleId)} · ${r.reason} · ${if (r.toStock) "на склад" else "списано"}")
                    Text(dateTime(r.createdAtEpochMs))
                }
            }
        }
    }
}
