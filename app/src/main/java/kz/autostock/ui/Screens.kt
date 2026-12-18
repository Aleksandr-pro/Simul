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
                1 -> ProductsTab(vm)
                2 -> SupplyHub(vm)
                3 -> SaleHub(vm)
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
private fun HistoryScreen(vm: AppViewModel) {
    val rows by vm.movements.collectAsState()
    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("История операций", style = MaterialTheme.typography.titleMedium) }
        item { Text("Записи не удаляются. Ошибки исправляются встречными движениями.") }
        items(rows, key = { it.id }) { r -> MovementCard(r, onCancel = { if (r.refId != null) vm.cancelSupplyDocument(r.refId) else vm.cancelSupply(r.id) }) }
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
