package com.example.farmfeed.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import com.example.farmfeed.feature.dashboard.DashboardScreen
import com.example.farmfeed.feature.formulation.FormulationScreen
import com.example.farmfeed.feature.history.HistoryScreen
import com.example.farmfeed.feature.ingredients.IngredientsScreen
import com.example.farmfeed.feature.livestock.LivestockScreen
import com.example.farmfeed.feature.production.ProductionScreen
import com.example.farmfeed.presentation.FarmfeedViewModel
import com.example.farmfeed.domain.usecase.CalculateFeedStockDays

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FarmfeedApp(model: FarmfeedViewModel, onSignOut: () -> Unit) {
    var destination by remember { mutableStateOf(AppDestination.Dashboard) }
    val animals by model.animals.collectAsState()
    val ingredients by model.ingredients.collectAsState()
    val feedCatalog by model.feedCatalog.collectAsState()
    val targets by model.targets.collectAsState()
    val history by model.history.collectAsState()
    val milkProduction by model.milkProduction.collectAsState()
    val dailyFeedDeductions by model.dailyFeedDeductions.collectAsState()
    val farmLocation by model.farmLocation.collectAsState()
    val lowStockThresholdDays by model.lowStockThresholdDays.collectAsState()
    val input = model.input
    val stockForecasts = remember(ingredients, history, animals, lowStockThresholdDays) {
        CalculateFeedStockDays.calculate(ingredients, history, lowStockThresholdDays, animals)
    }
    LaunchedEffect(destination) { model.refreshFarmData() }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                // Android 15 / targetSdk 36 draws the app behind the status bar.
                // Reserve that area before laying out the header content.
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 8.dp, end = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(com.example.farmfeed.R.drawable.farmfeed_mark),
                            contentDescription = "Farmfeed logo",
                            modifier = Modifier.padding(5.dp).fillMaxSize()
                        )
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    Text("Farmfeed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        if (destination == AppDestination.Dashboard) "Good morning, farmer" else destination.label,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1
                    )
                    model.message?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1) }
                }
                Surface(
                    onClick = onSignOut,
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.size(40.dp).semantics { contentDescription = "Sign out" }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("↪", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 0.dp
            ) {
                AppDestination.entries.forEach { item ->
                    NavigationBarItem(
                        selected = item == destination,
                        onClick = { destination = item },
                        icon = { Text(item.glyph, style = MaterialTheme.typography.titleSmall, maxLines = 1) },
                        label = { Text(item.label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), maxLines = 1, softWrap = false) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        }
    ) { padding ->
        val body = Modifier.padding(padding).fillMaxSize()
        when (destination) {
            AppDestination.Dashboard -> DashboardScreen(
                modifier = body,
                animals = animals,
                ingredients = ingredients,
                milkProduction = milkProduction,
                history = history,
                farmLocation = farmLocation,
                deductions = dailyFeedDeductions,
                stockForecasts = stockForecasts,
                lowStockThresholdDays = lowStockThresholdDays
            ) { destination = it }
            AppDestination.Livestock -> LivestockScreen(body, animals, targets, farmLocation, model::addAnimal, model::deleteAnimal, model::addTarget, model::updateFarmLocation) { id -> model.selectAnimal(id); destination = AppDestination.Formulate }
            AppDestination.Production -> ProductionScreen(body, animals, milkProduction, model::saveMilkProduction, model::deleteMilkProduction) { destination = AppDestination.Livestock }
            AppDestination.Formulate -> FormulationScreen(
                modifier = body,
                animals = animals,
                ingredients = ingredients,
                targets = targets,
                milkProduction = milkProduction,
                history = history,
                animalId = input.animalId,
                batch = input.batchKg,
                notUsedFeeds = input.notUsedFeeds,
                programDays = input.programDays,
                feedingTime = input.feedingTime,
                mixPerAnimalKgPerDay = input.mixPerCowKgPerDay,
                feedingsPerDay = input.feedingsPerDay,
                selectAnimal = model::selectAnimal,
                generate = model::generatePantryMix,
                setProgramDays = model::setProgramDays,
                setFeedingTime = model::setFeedingTime,
                setMixPerAnimalKgPerDay = model::setMixPerCowKgPerDay,
                setFeedingsPerDay = model::setFeedingsPerDay,
                result = model.result(),
                applySuggestion = model::applyNutritionSuggestion,
                markingFed = model.markingFed,
                markAsFed = model::markAsFed,
                undoFeeding = model::undoFeedingEvent,
                save = model::saveResult
            )
            AppDestination.Ingredients -> IngredientsScreen(
                modifier = body,
                ingredients = ingredients,
                catalog = feedCatalog,
                forecasts = stockForecasts,
                lowStockThresholdDays = lowStockThresholdDays,
                onThresholdChange = model::updateLowStockThresholdDays,
                update = model::updateIngredient,
                add = model::addIngredient,
                delete = model::deleteIngredient
            )
            AppDestination.History -> HistoryScreen(
                modifier = body,
                history = history,
                animals = animals,
                ingredients = ingredients,
                stockForecasts = stockForecasts,
                delete = model::deleteFormulation,
                resume = model::resumeLowStockFeedProgram,
                pause = model::pauseFeedProgram,
                updateSettings = model::updateFeedProgramSettings
            ) { destination = AppDestination.Formulate }
        }
    }
}


