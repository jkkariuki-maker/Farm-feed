package com.example.farmfeed.feature.livestock

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.farmfeed.domain.model.*
import java.util.UUID

private val kenyaCounties = listOf(
    "Baringo", "Bomet", "Bungoma", "Busia", "Elgeyo-Marakwet", "Embu", "Garissa", "Homa Bay", "Isiolo", "Kajiado", "Kakamega", "Kericho", "Kiambu", "Kilifi", "Kirinyaga", "Kisii", "Kisumu", "Kitui", "Kwale", "Laikipia", "Lamu", "Machakos", "Makueni", "Mandera", "Marsabit", "Meru", "Migori", "Mombasa", "Murang'a", "Nairobi", "Nakuru", "Nandi", "Narok", "Nyamira", "Nyandarua", "Nyeri", "Samburu", "Siaya", "Taita-Taveta", "Tana River", "Tharaka-Nithi", "Trans Nzoia", "Turkana", "Uasin Gishu", "Vihiga", "Wajir", "West Pokot"
)

private fun stagesFor(category: AnimalCategory): List<String> = when (category) {
    AnimalCategory.DAIRY_CATTLE -> listOf("Calf", "Heifer / growing", "Lactating dairy", "Dry / pregnant")
    AnimalCategory.BEEF_CATTLE -> listOf("Calf", "Growing", "Finishing")
    AnimalCategory.POULTRY -> listOf("Eggs · chick starter", "Eggs · pullet grower", "Eggs · layer", "Meat · broiler starter", "Meat · broiler grower", "Meat · broiler finisher")
    AnimalCategory.PIGS -> listOf("Meat · weaner", "Meat · grower", "Meat · finisher")
    AnimalCategory.GOATS -> listOf("Meat · growing", "Meat · finishing", "Dairy · growing replacement", "Dairy · lactating", "Dairy · dry / pregnant")
    AnimalCategory.SHEEP -> listOf("Growing", "Finishing", "Breeding ewe")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LivestockScreen(
    modifier: Modifier,
    animals: List<AnimalGroup>,
    targets: List<NutrientTarget>,
    farmLocation: String,
    addAnimal: (AnimalGroup) -> Unit,
    deleteAnimal: (String) -> Unit,
    addTarget: (NutrientTarget) -> Unit,
    updateFarmLocation: (String) -> Unit,
    selectAnimal: (String) -> Unit
) {
    var adding by remember { mutableStateOf(false) }
    var addingTarget by remember { mutableStateOf(false) }
    var selectedCounty by remember(farmLocation) { mutableStateOf(farmLocation.ifBlank { "Nairobi" }) }
    var countyMenu by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<AnimalGroup?>(null) }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            ElevatedCard(shape = MaterialTheme.shapes.large) { Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Farm location", style = MaterialTheme.typography.titleMedium)
                ExposedDropdownMenuBox(expanded = countyMenu, onExpandedChange = { countyMenu = !countyMenu }) {
                    OutlinedTextField(selectedCounty, {}, readOnly = true, label = { Text("County") }, modifier = Modifier.menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryNotEditable, enabled = true).fillMaxWidth())
                    ExposedDropdownMenu(expanded = countyMenu, onDismissRequest = { countyMenu = false }) {
                        kenyaCounties.forEach { county -> DropdownMenuItem(text = { Text(county) }, onClick = { selectedCounty = county; countyMenu = false }) }
                    }
                }
                Button(onClick = { updateFarmLocation(selectedCounty) }, modifier = Modifier.fillMaxWidth()) { Text("Save county") }
            } }
        }
        item { Text("Animal groups", style = MaterialTheme.typography.titleMedium) }
        item { Button(onClick = { adding = !adding }, modifier = Modifier.fillMaxWidth()) { Text(if (adding) "Cancel" else "＋ Add animal group") } }
        if (adding) item { AddAnimalForm { addAnimal(it); adding = false } }
        item { OutlinedButton(onClick = { addingTarget = !addingTarget }, modifier = Modifier.fillMaxWidth()) { Text(if (addingTarget) "Cancel target setup" else "＋ Custom nutrition target") } }
        if (addingTarget) item { AddTargetForm { addTarget(it); addingTarget = false } }
        items(animals, key = { it.id }) { animal ->
            val target = targets.firstOrNull { it.category == animal.category && it.stage == animal.stage }
            ElevatedCard(shape = MaterialTheme.shapes.large) { Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("${animal.category.emoji} ${animal.name}", style = MaterialTheme.typography.titleMedium)
                Text("${animal.breed.ifBlank { animal.category.label }} · ${animal.stage}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${animal.headCount} head  ·  ${animal.weightKg.toInt()} kg average  ·  ${animal.ageMonths} months", style = MaterialTheme.typography.bodySmall)
                animal.growthGoalKgPerDay?.let { Text("Growth goal: $it kg/day", style = MaterialTheme.typography.bodySmall) }
                animal.targetMilkLitresPerDay?.let { Text("Milk target: $it L/day", style = MaterialTheme.typography.bodySmall) }
                Text(target?.let { "Protein ≥ ${it.proteinMinPct}%  ·  energy ≥ ${it.energyMinMcalKg} Mcal/kg" } ?: "No nutrition target set", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                target?.let { Text("Source: ${it.source}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { selectAnimal(animal.id) }) { Text("View feed plan  →") }
                    TextButton(onClick = { pendingDelete = animal }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
            } }
        }
    }
    pendingDelete?.let { animal ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${animal.name}?") },
            text = { Text("This removes the animal group and its milk records. Saved feed plan history will remain without this group attached.") },
            confirmButton = { TextButton(onClick = { deleteAnimal(animal.id); pendingDelete = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun AddAnimalForm(onSave: (AnimalGroup) -> Unit) {
    var category by remember { mutableStateOf(AnimalCategory.DAIRY_CATTLE) }
    var name by remember { mutableStateOf("") }
    var breed by remember { mutableStateOf("") }
    var stage by remember { mutableStateOf(stagesFor(category).first()) }
    var age by remember { mutableStateOf("") }
    var weight by remember { mutableStateOf("") }
    var count by remember { mutableStateOf("1") }
    var gainGoal by remember { mutableStateOf("") }
    var targetMilk by remember { mutableStateOf("") }
    var categoryMenu by remember { mutableStateOf(false) }
    var stageMenu by remember { mutableStateOf(false) }
    ElevatedCard { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        ExposedDropdownMenuBox(expanded = categoryMenu, onExpandedChange = { categoryMenu = !categoryMenu }) {
            OutlinedTextField(category.label, {}, readOnly = true, label = { Text("Animal type / purpose") }, modifier = Modifier.menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryNotEditable, enabled = true).fillMaxWidth())
            ExposedDropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                AnimalCategory.entries.forEach { option -> DropdownMenuItem(text = { Text(option.label) }, onClick = { category = option; stage = stagesFor(option).first(); categoryMenu = false }) }
            }
        }
        ExposedDropdownMenuBox(expanded = stageMenu, onExpandedChange = { stageMenu = !stageMenu }) {
            OutlinedTextField(stage, {}, readOnly = true, label = { Text("Production stage / goal") }, modifier = Modifier.menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryNotEditable, enabled = true).fillMaxWidth())
            ExposedDropdownMenu(expanded = stageMenu, onDismissRequest = { stageMenu = false }) {
                stagesFor(category).forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { stage = option; stageMenu = false }) }
            }
        }
        OutlinedTextField(name, { name = it }, label = { Text("Group name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(breed, { breed = it }, label = { Text("Breed (e.g. Friesian, Sahiwal, Kienyeji)") }, modifier = Modifier.fillMaxWidth())
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 380.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(age, { age = it }, label = { Text("Age (months)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f), singleLine = true)
                        OutlinedTextField(weight, { weight = it }, label = { Text("Avg weight (kg)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true)
                    }
                    OutlinedTextField(count, { count = it }, label = { Text("Number of animals") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(), singleLine = true)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(age, { age = it }, label = { Text("Age (months)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(weight, { weight = it }, label = { Text("Avg weight (kg)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(count, { count = it }, label = { Text("Head") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f), singleLine = true)
                }
            }
        }
        if (category == AnimalCategory.BEEF_CATTLE || category == AnimalCategory.PIGS || category == AnimalCategory.GOATS || category == AnimalCategory.SHEEP || (category == AnimalCategory.POULTRY && stage.contains("Meat"))) {
            OutlinedTextField(gainGoal, { gainGoal = it }, label = { Text("Target growth (kg/day, optional)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        }
        if (category == AnimalCategory.DAIRY_CATTLE && stage.contains("Lactating")) {
            OutlinedTextField(targetMilk, { targetMilk = it }, label = { Text("Milk target (L/day)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        }
        Text("Enter the breed and realistic production goal for this group. Breed capacity guidance will be added with verified regional references.", style = MaterialTheme.typography.bodySmall)
        Button(onClick = {
            onSave(AnimalGroup(
                id = UUID.randomUUID().toString(), name = name.ifBlank { "${category.label} group" }, category = category,
                stage = stage, ageMonths = age.toIntOrNull() ?: 0, weightKg = weight.toDoubleOrNull() ?: 0.0,
                headCount = count.toIntOrNull()?.coerceAtLeast(1) ?: 1, breed = breed.trim(),
                growthGoalKgPerDay = gainGoal.toDoubleOrNull(), targetMilkLitresPerDay = targetMilk.toDoubleOrNull()
            ))
        }, modifier = Modifier.fillMaxWidth()) { Text("Save animal group") }
    } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun AddTargetForm(onSave: (NutrientTarget) -> Unit) {
    var category by remember { mutableStateOf(AnimalCategory.DAIRY_CATTLE) }
    var stage by remember { mutableStateOf(stagesFor(category).first()) }
    var protein by remember { mutableStateOf("") }; var proteinMax by remember { mutableStateOf("") }
    var energy by remember { mutableStateOf("") }; var energyMax by remember { mutableStateOf("") }
    var fiberMin by remember { mutableStateOf("") }; var fiberMax by remember { mutableStateOf("") }
    var calciumMin by remember { mutableStateOf("") }; var calciumMax by remember { mutableStateOf("") }; var source by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }; var stageExpanded by remember { mutableStateOf(false) }
    val p = protein.toDoubleOrNull(); val pMax = proteinMax.toDoubleOrNull()
    val e = energy.toDoubleOrNull(); val eMax = energyMax.toDoubleOrNull()
    val fMin = fiberMin.toDoubleOrNull(); val fMax = fiberMax.toDoubleOrNull()
    val cMin = calciumMin.toDoubleOrNull(); val cMax = calciumMax.toDoubleOrNull()
    val valid = p != null && p in 0.0..100.0 && (proteinMax.isBlank() || pMax?.let { it in p..100.0 } == true) &&
        e != null && e >= 0 && (energyMax.isBlank() || eMax?.let { it >= e } == true) &&
        fMin != null && fMin in 0.0..100.0 && fMax != null && fMax >= fMin && fMax <= 100.0 &&
        (calciumMin.isBlank() && calciumMax.isBlank() || cMin != null && cMin in 0.0..100.0 && (calciumMax.isBlank() || cMax?.let { it in cMin..100.0 } == true)) && source.isNotBlank()
    ElevatedCard { Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text("Custom target", style = MaterialTheme.typography.titleMedium)
        Text("Use values from a trusted nutrition reference. These are not breed presets.")
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
            OutlinedTextField(category.label, {}, readOnly = true, label = { Text("Species") }, modifier = Modifier.menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryNotEditable, enabled = true).fillMaxWidth())
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) { AnimalCategory.entries.forEach { c -> DropdownMenuItem(text = { Text(c.label) }, onClick = { category = c; stage = stagesFor(c).first(); expanded = false }) } }
        }
        ExposedDropdownMenuBox(expanded = stageExpanded, onExpandedChange = { stageExpanded = !stageExpanded }) {
            OutlinedTextField(stage, {}, readOnly = true, label = { Text("Stage") }, modifier = Modifier.menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryNotEditable, enabled = true).fillMaxWidth())
            ExposedDropdownMenu(expanded = stageExpanded, onDismissRequest = { stageExpanded = false }) { stagesFor(category).forEach { s -> DropdownMenuItem(text = { Text(s) }, onClick = { stage = s; stageExpanded = false }) } }
        }
        OutlinedTextField(protein, { protein = it }, label = { Text("Minimum protein (%)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(proteinMax, { proteinMax = it }, label = { Text("Maximum protein (%) · optional") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(energy, { energy = it }, label = { Text("Minimum energy (Mcal/kg)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(energyMax, { energyMax = it }, label = { Text("Maximum energy (Mcal/kg) · optional") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(fiberMin, { fiberMin = it }, label = { Text("Minimum fibre (%)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(fiberMax, { fiberMax = it }, label = { Text("Maximum fibre (%)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(calciumMin, { calciumMin = it }, label = { Text("Minimum calcium (%) · optional") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(calciumMax, { calciumMax = it }, label = { Text("Maximum calcium (%) · optional") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(source, { source = it }, label = { Text("Reference source") }, modifier = Modifier.fillMaxWidth())
        Text("Optional calcium targets are checked only when the feed entries include calcium values.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(enabled = valid, onClick = { onSave(NutrientTarget(category, stage, p!!, e!!, fMin!!, fMax!!, source.trim(), pMax, eMax, cMin, cMax)) }, modifier = Modifier.fillMaxWidth()) { Text("Save target") }
    } }
}
