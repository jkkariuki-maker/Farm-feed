package com.example.farmfeed.feature.ingredients

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.farmfeed.domain.model.*
import com.example.farmfeed.domain.usecase.FeedStockForecast
import java.util.UUID

private fun Ingredient.matchesAudience(selected: FeedAudience?): Boolean =
    selected == null || (if (selected == FeedAudience.GENERAL) {
        FeedAudience.GENERAL in audiences
    } else {
        FeedAudience.GENERAL in audiences || selected in audiences
    })

@Composable
fun IngredientsScreen(
    modifier: Modifier,
    ingredients: List<Ingredient>,
    catalog: List<Ingredient>,
    forecasts: List<FeedStockForecast>,
    lowStockThresholdDays: Int,
    onThresholdChange: (Int) -> Unit,
    update: (Ingredient) -> Unit,
    add: (Ingredient) -> Unit,
    delete: (String) -> Unit
) {
    var adding by remember { mutableStateOf(false) }
    var showCatalog by remember { mutableStateOf(false) }
    var catalogSearch by remember { mutableStateOf("") }
    var selectedAudience by remember { mutableStateOf<FeedAudience?>(null) }
    var runningLowOnly by remember { mutableStateOf(false) }
    var threshold by remember(lowStockThresholdDays) { mutableIntStateOf(lowStockThresholdDays) }
    var stockEditing by remember { mutableStateOf<Ingredient?>(null) }
    var stockText by remember { mutableStateOf("") }
    var deleteEditing by remember { mutableStateOf<Ingredient?>(null) }
    val context = LocalContext.current
    var notificationsEnabled by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> notificationsEnabled = granted }
    val lowStockIds = remember(forecasts) { forecasts.filter { it.isRunningLow }.mapTo(mutableSetOf()) { it.ingredientId } }
    val availableLowStock = ingredients.filter { it.id in lowStockIds }
    val audienceIngredients = ingredients.filter { it.matchesAudience(selectedAudience) }
    val shownIngredients = audienceIngredients.filter { !runningLowOnly || it.id in lowStockIds }
    val shownCatalog = catalog.filter { it.matchesAudience(selectedAudience) && it.name.contains(catalogSearch, true) }
    Box(modifier) {
      LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ElevatedCard(shape = MaterialTheme.shapes.large) { Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Your feed stock", style = MaterialTheme.typography.titleMedium)
            Text("${ingredients.count { it.stockAmount > 0 }} feed types with stock · ${ingredients.size} in your pantry", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Update quantities when you buy, use, or discard feed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } } }
        item {
            ElevatedCard(shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Low-stock alerts", style = MaterialTheme.typography.titleSmall)
                    Text("Warn me when a feed has fewer than this many days left", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Threshold", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = { val next = (threshold - 1).coerceAtLeast(1); threshold = next; onThresholdChange(next) },
                                enabled = threshold > 1,
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                contentPadding = PaddingValues(0.dp)
                            ) { Text("−", style = MaterialTheme.typography.titleLarge) }
                            Text("$threshold days", style = MaterialTheme.typography.titleSmall)
                            OutlinedButton(
                                onClick = { val next = (threshold + 1).coerceAtMost(14); threshold = next; onThresholdChange(next) },
                                enabled = threshold < 14,
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                contentPadding = PaddingValues(0.dp)
                            ) { Text("+", style = MaterialTheme.typography.titleLarge) }
                        }
                    }
                    if (Build.VERSION.SDK_INT >= 33 && !notificationsEnabled) {
                        OutlinedButton(onClick = { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text("Enable low-stock notifications")
                        }
                    } else {
                        Text("A background check runs daily. Threshold range: 1–14 days.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (availableLowStock.isNotEmpty()) item {
            ElevatedCard(shape = MaterialTheme.shapes.large, colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${availableLowStock.size} feeds running low", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    Text(availableLowStock.take(3).joinToString(" · ") { feed ->
                        val days = forecasts.firstOrNull { it.ingredientId == feed.id }?.daysRemaining ?: 0.0
                        "${feed.name}: ${"%.1f".format(days)} days left"
                    }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
        item { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selectedAudience == null, { selectedAudience = null }, label = { Text("All") })
            FeedAudience.entries.forEach { audience -> FilterChip(selectedAudience == audience, { selectedAudience = audience }, label = { Text(audience.label) }) }
        } }
        item {
            FilterChip(
                selected = runningLowOnly,
                onClick = { runningLowOnly = !runningLowOnly },
                label = { Text("Running low · ${audienceIngredients.count { it.id in lowStockIds }}") }
            )
        }
        item { Text("General feeds can be used for any animal group.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item { OutlinedButton(onClick = { showCatalog = !showCatalog }, modifier = Modifier.fillMaxWidth()) { Text(if (showCatalog) "Hide feed database" else "Browse feed database") } }
        if (showCatalog) item { OutlinedTextField(catalogSearch, { catalogSearch = it }, label = { Text("Search feeds") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
        if (showCatalog && shownCatalog.isEmpty()) item { Text("No matching feeds for this group.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (showCatalog) items(shownCatalog, key = { it.id }) { reference ->
            val added = ingredients.any { it.name.equals(reference.name, true) }
            ElevatedCard(shape = MaterialTheme.shapes.large) { Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(reference.name, style = MaterialTheme.typography.titleSmall)
                    Text(reference.audiences.joinToString(" · ") { it.label }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                TextButton(enabled = !added, onClick = { add(reference.copy(id = UUID.randomUUID().toString())) }) { Text(if (added) "Added ✓" else "＋ Add") }
            } }
        }
        item { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Pantry feeds", style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { adding = !adding }) { Text(if (adding) "Cancel" else "＋ Add custom") }
        } }
        if (adding) item { AddIngredientForm(catalog) { add(it); adding = false } }
        if (shownIngredients.isEmpty() && !adding) item { ElevatedCard { Text(if (runningLowOnly) "No feeds are below your warning threshold." else "No feeds in this group yet. Add a database feed or create a custom feed.", Modifier.padding(14.dp)) } }
        items(shownIngredients, key = { it.id }) { item ->
            val forecast = forecasts.firstOrNull { it.ingredientId == item.id }
            val days = forecast?.daysRemaining
            val isLow = forecast?.isRunningLow == true
            ElevatedCard(shape = MaterialTheme.shapes.large) { Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(item.name, style = MaterialTheme.typography.titleSmall)
                        Text("${"%.1f".format(item.stockAmount)} ${item.unit.shortLabel} remaining", style = MaterialTheme.typography.bodyMedium, color = if (item.stockAmount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        Text(if (item.available) "Included in feed plans" else "Hidden from feed plans", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = item.available, onCheckedChange = { update(item.copy(available = it)) })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    AssistChip(
                        onClick = { runningLowOnly = isLow },
                        label = { Text(when { days == null -> "Good · no active use"; isLow -> "Low · ${"%.1f".format(days)} days left"; else -> "Good · ${"%.1f".format(days)} days left" }) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = if (isLow) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                            labelColor = if (isLow) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    )
                }
                if (days != null) LinearProgressIndicator(
                    progress = { (days / threshold.coerceAtLeast(1)).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = if (isLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Text(item.audiences.joinToString(" · ") { it.label }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                OutlinedButton(onClick = { stockEditing = item; stockText = item.stockAmount.toString().removeSuffix(".0") }, modifier = Modifier.fillMaxWidth()) { Text("Update remaining stock") }
                TextButton(onClick = { deleteEditing = item }, modifier = Modifier.fillMaxWidth()) { Text("Delete feed from pantry", color = MaterialTheme.colorScheme.error) }
            } }
        }
        item { Text("Nutrient figures are starter estimates. Check the actual feed label or laboratory analysis.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
    }
      stockEditing?.let { editing ->
        val parsed = stockText.toDoubleOrNull()
        AlertDialog(
            onDismissRequest = { stockEditing = null },
            title = { Text("Update pantry stock") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(editing.name)
                OutlinedTextField(stockText, { stockText = it }, label = { Text("Amount remaining (${editing.unit.shortLabel})") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                Text("Enter the amount currently on hand. Use 0 when it is finished.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } },
            confirmButton = { TextButton(enabled = parsed != null && parsed >= 0, onClick = { update(editing.copy(stockAmount = parsed!!)); stockEditing = null }) { Text("Save stock") } },
            dismissButton = { TextButton(onClick = { stockEditing = null }) { Text("Cancel") } }
        )
      }
      deleteEditing?.let { deleting ->
        AlertDialog(
            onDismissRequest = { deleteEditing = null },
            title = { Text("Delete this feed?") },
            text = { Text("Remove ${deleting.name} from your pantry? Saved feed plans will keep the ingredient name in their history.") },
            confirmButton = { TextButton(onClick = { delete(deleting.id); deleteEditing = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleteEditing = null }) { Text("Cancel") } }
        )
      }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddIngredientForm(catalog: List<Ingredient>, onSave: (Ingredient) -> Unit) {
    var name by remember { mutableStateOf("") }
    var reference by remember { mutableStateOf<Ingredient?>(null) }
    var search by remember { mutableStateOf("") }
    var audiences by remember { mutableStateOf(setOf(FeedAudience.GENERAL)) }
    var unit by remember { mutableStateOf(FeedUnit.KG) }
    var density by remember { mutableStateOf("") }
    var calcium by remember { mutableStateOf("") }
    var stock by remember { mutableStateOf("0") }
    var referenceOpen by remember { mutableStateOf(false) }
    var unitOpen by remember { mutableStateOf(false) }
    val selectedReference = reference ?: catalog.firstOrNull { it.name.equals(name.trim(), true) }
    val densityValue = density.toDoubleOrNull()
    val stockValue = stock.toDoubleOrNull()
    val calciumValue = calcium.toDoubleOrNull()
    val valid = name.isNotBlank() && selectedReference != null && stockValue?.let { it >= 0 } == true && (unit == FeedUnit.KG || densityValue?.let { it > 0 } == true) && (calcium.isBlank() || calciumValue?.let { it in 0.0..100.0 } == true)
    ElevatedCard { Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("New feed", style = MaterialTheme.typography.titleMedium)
        Text("Name your feed, then choose the closest feed type so Farmfeed can use its rough nutrient estimates.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(name, { value ->
            name = value
            reference = null
            catalog.firstOrNull { it.name.equals(value.trim(), true) }?.let { ref ->
                audiences = ref.audiences
                unit = ref.unit
                density = ref.densityKgPerLitre?.toString().orEmpty()
                calcium = ref.minerals.entries.firstOrNull { it.key.equals("calcium_pct", true) || it.key.equals("calcium", true) }?.value?.toString().orEmpty()
            }
        }, label = { Text("Name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        ExposedDropdownMenuBox(expanded = referenceOpen, onExpandedChange = { referenceOpen = !referenceOpen }) {
            OutlinedTextField(if (referenceOpen) search else selectedReference?.name.orEmpty(), { search = it; referenceOpen = true }, label = { Text("Closest feed type") }, placeholder = { Text("Search feed types") }, modifier = Modifier.menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryEditable, enabled = true).fillMaxWidth(), singleLine = true)
            ExposedDropdownMenu(expanded = referenceOpen, onDismissRequest = { referenceOpen = false }) {
                catalog.filter { it.name.contains(search, true) }.forEach { ref -> DropdownMenuItem(text = { Text(ref.name) }, onClick = { reference = ref; search = ""; audiences = ref.audiences; unit = ref.unit; density = ref.densityKgPerLitre?.toString().orEmpty(); calcium = ref.minerals.entries.firstOrNull { it.key.equals("calcium_pct", true) || it.key.equals("calcium", true) }?.value?.toString().orEmpty(); referenceOpen = false }) }
            }
        }
        selectedReference?.let { ref ->
            ElevatedCard {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Feed values from ${ref.name} will be used in the analysis.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text("Feed groups · select all that apply", style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FeedAudience.entries.forEach { option ->
                FilterChip(selected = option in audiences, onClick = {
                    audiences = if (option in audiences) audiences - option else audiences + option
                }, label = { Text(option.label) })
            }
        }
        Text("General makes this feed available to all animal groups.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ExposedDropdownMenuBox(expanded = unitOpen, onExpandedChange = { unitOpen = !unitOpen }) {
            OutlinedTextField(unit.label, {}, readOnly = true, label = { Text("Measured in") }, modifier = Modifier.menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryNotEditable, enabled = true).fillMaxWidth())
            ExposedDropdownMenu(expanded = unitOpen, onDismissRequest = { unitOpen = false }) { FeedUnit.entries.forEach { option -> DropdownMenuItem(text = { Text(option.label) }, onClick = { unit = option; unitOpen = false }) } }
        }
        if (unit == FeedUnit.LITRE) OutlinedTextField(density, { density = it }, label = { Text("Density (kg/L)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(calcium, { calcium = it }, label = { Text("Calcium (%) · optional") }, supportingText = { Text("Needed only when your group has a calcium target") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(stock, { stock = it }, label = { Text("Amount currently in pantry (${unit.shortLabel})") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(), singleLine = true)
        Button(enabled = valid, onClick = {
            val ref = requireNotNull(selectedReference)
            val minerals = ref.minerals.toMutableMap().apply { if (calciumValue != null) put("calcium_pct", calciumValue) }
            onSave(Ingredient(UUID.randomUUID().toString(), name.trim(), ref.proteinPct, ref.energyMcalKg, ref.fiberPct, minerals, sourceNote = "Rough nutrient estimates copied from ${ref.name}. Verify the actual product label or laboratory analysis.", audiences = audiences.ifEmpty { setOf(FeedAudience.GENERAL) }, unit = unit, densityKgPerLitre = if (unit == FeedUnit.LITRE) densityValue else null, stockAmount = stockValue ?: 0.0))
        }, modifier = Modifier.fillMaxWidth()) { Text("Save feed") }
    } }
}
