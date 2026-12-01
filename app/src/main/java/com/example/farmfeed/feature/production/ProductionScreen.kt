package com.example.farmfeed.feature.production

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.farmfeed.domain.model.AnimalCategory
import com.example.farmfeed.domain.model.AnimalGroup
import com.example.farmfeed.domain.model.MilkProductionRecord
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductionScreen(
    modifier: Modifier,
    animals: List<AnimalGroup>,
    records: List<MilkProductionRecord>,
    save: (groupId: String, totalLitres: String, cowsMilked: String) -> Unit,
    delete: (String) -> Unit,
    onAddGroup: () -> Unit
) {
    val dairyGroups = animals.filter { it.category == AnimalCategory.DAIRY_CATTLE && it.stage.contains("lactat", ignoreCase = true) }
    var selectedId by remember(dairyGroups) { mutableStateOf(dairyGroups.firstOrNull()?.id.orEmpty()) }
    val selectedGroup = dairyGroups.firstOrNull { it.id == selectedId } ?: dairyGroups.firstOrNull()
    var totalLitres by remember(selectedId) { mutableStateOf("") }
    var cowsMilked by remember(selectedId, selectedGroup?.headCount) { mutableStateOf(selectedGroup?.headCount?.toString().orEmpty()) }
    var groupMenu by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<MilkProductionRecord?>(null) }
    val today = LocalDate.now().toString()
    val todayRecords = records.filter { it.recordDate == today }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { ElevatedCard(shape = MaterialTheme.shapes.large) { Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Today's milk", style = MaterialTheme.typography.titleMedium)
            Text("${"%.1f".format(todayRecords.sumOf { it.totalLitres })} L recorded across ${todayRecords.sumOf { it.cowsMilked }} cows", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
            Text("Records are saved by date and dairy group.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } } }
        if (dairyGroups.isEmpty()) {
            item {
                ElevatedCard(shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Add a lactating dairy group", style = MaterialTheme.typography.titleMedium)
                        Text("Create a dairy group with the Lactating stage to begin recording milk production.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = onAddGroup, modifier = Modifier.fillMaxWidth()) { Text("Add dairy group") }
                    }
                }
            }
        } else {
            item { ElevatedCard(shape = MaterialTheme.shapes.large) { Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Record today's milk", style = MaterialTheme.typography.titleMedium)
                ExposedDropdownMenuBox(expanded = groupMenu, onExpandedChange = { groupMenu = !groupMenu }) {
                    OutlinedTextField(selectedGroup?.let { "${it.name} · ${it.headCount} head" } ?: "Select dairy group", {}, readOnly = true, label = { Text("Lactating group") }, modifier = Modifier.menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryNotEditable, enabled = true).fillMaxWidth())
                    ExposedDropdownMenu(expanded = groupMenu, onDismissRequest = { groupMenu = false }) { dairyGroups.forEach { group ->
                        DropdownMenuItem(text = { Text("${group.name} · ${group.headCount} head") }, onClick = { selectedId = group.id; groupMenu = false })
                    } }
                }
                OutlinedTextField(totalLitres, { totalLitres = it }, label = { Text("Total milk today (litres)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(cowsMilked, { cowsMilked = it.filter(Char::isDigit) }, label = { Text("Cows milked") }, supportingText = { Text("Up to ${selectedGroup?.headCount ?: 0} in this group") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(), singleLine = true)
                val parsedLitres = totalLitres.toDoubleOrNull()
                val parsedCows = cowsMilked.toIntOrNull()
                val valid = parsedLitres != null && parsedLitres >= 0 && parsedCows != null && selectedGroup != null && parsedCows in 1..selectedGroup.headCount
                Button(enabled = valid, onClick = { save(selectedGroup!!.id, totalLitres, cowsMilked) }, modifier = Modifier.fillMaxWidth()) { Text("Save production") }
            } } }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Production history", style = MaterialTheme.typography.titleMedium)
                Text(records.size.toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (records.isEmpty()) item { Text("Milk records will appear here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(records.sortedByDescending { it.recordDate }, key = { it.id }) { record ->
            val group = animals.firstOrNull { it.id == record.animalGroupId }
            ElevatedCard(shape = MaterialTheme.shapes.large) { Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(group?.name ?: "Dairy group", style = MaterialTheme.typography.titleSmall)
                        Text(record.recordDate, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { pendingDelete = record }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
                Text("${"%.1f".format(record.totalLitres)} L total · ${record.cowsMilked} cows · ${"%.1f".format(record.totalLitres / record.cowsMilked)} L/cow", style = MaterialTheme.typography.bodyMedium)
            } }
        }
    }
    pendingDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete milk record?") },
            text = { Text("Remove the ${record.recordDate} production entry of ${"%.1f".format(record.totalLitres)} L?") },
            confirmButton = { TextButton(onClick = { delete(record.id); pendingDelete = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}
