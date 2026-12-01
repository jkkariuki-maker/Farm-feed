package com.example.farmfeed.domain.model

/** Rough starter estimates. Verify values against the product label or a laboratory analysis. */
object StandardFeedCatalog {
    private fun feed(
        id: String, name: String, protein: Double, energy: Double, fiber: Double,
        audiences: Set<FeedAudience> = setOf(FeedAudience.GENERAL),
        unit: FeedUnit = FeedUnit.KG, density: Double? = null,
        source: String = "Rough starter estimate only. Feed quality and product labels vary; use the manufacturer's analysis or a laboratory result."
    ) = Ingredient(
        id = id, name = name, proteinPct = protein, energyMcalKg = energy,
        fiberPct = fiber, minerals = emptyMap(),
        sourceNote = source, audiences = audiences, unit = unit, densityKgPerLitre = density
    )

    val entries = listOf(
        feed("catalog-dairy-meal", "Dairy meal", 15.0, 2.55, 9.0, setOf(FeedAudience.DAIRY_COWS)),
        feed("catalog-high-protein-dairy-meal", "High-protein dairy meal", 18.0, 2.60, 8.0, setOf(FeedAudience.DAIRY_COWS)),
        feed("catalog-beef-meal", "Beef / cattle finisher meal", 14.0, 2.70, 8.0, setOf(FeedAudience.BEEF_COWS)),
        feed("catalog-calf-starter", "Calf starter meal", 0.0, 0.0, 0.0, setOf(FeedAudience.CALVES), source = "Enter the nutrient values from the calf starter label before using this feed in estimates."),
        feed("catalog-calf-milk-replacer", "Calf milk replacer powder", 0.0, 0.0, 0.0, setOf(FeedAudience.CALVES), source = "Enter the nutrient values from the product label before using this feed in estimates."),
        feed("catalog-maize-grain", "Maize grain / crushed maize", 9.0, 3.30, 2.5),
        feed("catalog-maize-germ", "Maize germ", 11.0, 3.00, 8.0),
        feed("catalog-maize-bran", "Maize bran", 10.0, 2.50, 10.0),
        feed("catalog-wheat-bran", "Wheat bran", 15.0, 2.55, 11.0),
        feed("catalog-wheat-pollard", "Wheat pollard", 15.0, 2.60, 9.0),
        feed("catalog-rice-bran", "Rice bran / polishings", 13.0, 2.70, 10.0),
        feed("catalog-sorghum", "Sorghum grain", 10.0, 3.20, 3.0),
        feed("catalog-soya-meal", "Soybean meal / cake", 44.0, 3.00, 7.0),
        feed("catalog-sunflower-cake", "Sunflower seed cake", 30.0, 2.30, 20.0),
        feed("catalog-cotton-cake", "Cottonseed cake", 30.0, 2.40, 18.0),
        feed("catalog-groundnut-cake", "Groundnut cake", 40.0, 2.80, 8.0),
        feed("catalog-brewers-grain", "Brewers' spent grain (wet)", 6.0, 0.90, 4.0),
        feed("catalog-napier-fresh", "Fresh Napier grass", 2.5, 0.50, 8.0),
        feed("catalog-napier-silage", "Napier grass silage", 2.5, 0.65, 8.0),
        feed("catalog-maize-silage", "Maize silage", 2.2, 0.85, 6.6),
        feed("catalog-rhodes-hay", "Rhodes grass hay", 8.7, 1.67, 30.5),
        feed("catalog-lucerne-hay", "Lucerne / alfalfa hay", 17.0, 2.00, 25.0),
        feed("catalog-maize-stover", "Chopped maize stover / stalks", 7.0, 1.42, 28.0),
        feed("catalog-bean-haulms", "Bean stalks / haulms", 7.2, 1.64, 37.0),
        feed("catalog-calliandra", "Calliandra leaves", 20.0, 1.80, 20.0),
        feed("catalog-desmodium", "Desmodium forage", 18.0, 1.90, 25.0),
        feed("catalog-sugarcane-molasses", "Sugarcane molasses", 4.0, 1.68, 0.1, unit = FeedUnit.LITRE, density = 1.40),
        feed("catalog-limestone", "Limestone / feed lime", 0.0, 0.0, 0.0),
        feed("catalog-dcp", "Dicalcium phosphate (DCP)", 0.0, 0.0, 0.0),
        feed("catalog-mineral-premix", "Livestock mineral premix", 0.0, 0.0, 0.0),
        feed("catalog-salt", "Common salt / mineral salt", 0.0, 0.0, 0.0)
    )
}
