package com.example.domain.engine

enum class SoilType(val labelEn: String, val labelTa: String) {
    ALLUVIAL("Alluvial Soil (Delta)", "வண்டல் மண்"),
    RED("Red Loamy Soil", "செம்மண்"),
    BLACK("Black Cotton Soil", "கரிசல் மண்"),
    CLAY("Clay Soil", "களிமண்"),
    LOAMY("Sandy Loam", "மணல் கலந்த வண்டல்");

    companion object {
        fun fromString(raw: String?): SoilType = entries.firstOrNull { it.name == raw } ?: ALLUVIAL
    }
}

enum class TamilNaduSeason(val labelEn: String, val labelTa: String) {
    KURUVAI("Kuruvai (Jun–Sep)", "குறுவை (ஜூன்–செப்)"),
    SAMBA("Samba (Aug–Jan)", "சம்பா (ஆக–ஜன)"),
    THALADI("Thaladi (Oct–Feb)", "தாளடி (அக்–பிப்)"),
    NAVARAI("Navarai / Summer (Jan–May)", "நவரை / கோடை (ஜன–மே)");

    companion object {
        fun fromString(raw: String?): TamilNaduSeason = entries.firstOrNull { it.name == raw } ?: SAMBA
    }
}

enum class WaterAvailability(val labelEn: String, val labelTa: String) {
    ABUNDANT_CANAL("Abundant (Canal / Cauvery)", "நிறைவான நீர் (கால்வாய்)"),
    MODERATE_BOREWELL("Moderate (Borewell / Drip)", "மிதமான நீர் (ஆழ்துளை / சொட்டுநீர்)"),
    RAINFED_LIMITED("Limited / Rainfed", "குறைந்த நீர் / மானாவாரி");

    companion object {
        fun fromString(raw: String?): WaterAvailability =
            entries.firstOrNull { it.name == raw } ?: MODERATE_BOREWELL
    }
}

data class CropRecommendation(
    val cropNameEn: String,
    val cropNameTa: String,
    val suitabilityScore: Int,
    val durationDays: String,
    val reasoning: String,
    val advisoryNote: String
)

/**
 * Explainable Tamil Nadu agronomic recommendation engine.
 * Combines live meteorological conditions with farmer soil, season, and water availability.
 * Explicitly avoids guaranteeing yields.
 */
object CropRecommendationEngine {

    const val DISCLAIMER_EN =
        "Agronomic guidance only based on current weather and selected soil/water inputs. Crop yields are never guaranteed; consult your local Tamil Nadu Agricultural Extension Officer (TN-AGRISNET) before sowing."

    const val DISCLAIMER_TA =
        "தற்போதைய வானிலை மற்றும் மண்/நீர் தகவல்களின் அடிப்படையிலான வேளாண் வழிகாட்டுதல் மட்டுமே. விளைச்சல் உத்தரவாதம் இல்லை; விதைப்பதற்கு முன் உள்ளூர் வேளாண் விரிவாக்க அலுவலரை அணுகவும்."

    fun recommend(
        soil: SoilType,
        season: TamilNaduSeason,
        water: WaterAvailability,
        temperatureC: Double,
        rainfallProbabilityPct: Int
    ): List<CropRecommendation> {
        val results = mutableListOf<CropRecommendation>()

        // 1. Paddy (Kuruvai / Samba)
        if (water == WaterAvailability.ABUNDANT_CANAL &&
            (soil == SoilType.ALLUVIAL || soil == SoilType.CLAY) &&
            temperatureC in 20.0..38.0
        ) {
            results.add(
                CropRecommendation(
                    cropNameEn = "Paddy (Ponni / ADT Varieties)",
                    cropNameTa = "நெல் (பொன்னி / ADT ரகங்கள்)",
                    suitabilityScore = if (season == TamilNaduSeason.SAMBA || season == TamilNaduSeason.KURUVAI) 95 else 82,
                    durationDays = "105–135 days",
                    reasoning = "${soil.labelEn} retains moisture well under ${water.labelEn}. Observed ${temperatureC.toInt()}°C supports healthy tillering during ${season.labelEn}.",
                    advisoryNote = if (rainfallProbabilityPct >= 60) "High rain probability (${rainfallProbabilityPct}%): ensure field drainage channels are clear." else "Maintain 2–5 cm standing water during active vegetative stages."
                )
            )
        }

        // 2. Pulses (Black Gram / Green Gram)
        if (water != WaterAvailability.ABUNDANT_CANAL || season == TamilNaduSeason.THALADI || season == TamilNaduSeason.NAVARAI) {
            val score = when {
                soil == SoilType.BLACK || soil == SoilType.ALLUVIAL -> 90
                soil == SoilType.RED || soil == SoilType.LOAMY -> 84
                else -> 72
            }
            results.add(
                CropRecommendation(
                    cropNameEn = "Black Gram / Green Gram (Urad & Moong)",
                    cropNameTa = "உளுந்து / பாசிப்பயறு",
                    suitabilityScore = score,
                    durationDays = "65–75 days",
                    reasoning = "Short-duration nitrogen-fixing legumes perform reliably in ${soil.labelEn} with ${water.labelEn} and ${temperatureC.toInt()}°C daytime warmth.",
                    advisoryNote = "Ideal rice-fallow or intercrop option; avoid waterlogging if rainfall exceeds forecast."
                )
            )
        }

        // 3. Groundnut
        if ((soil == SoilType.RED || soil == SoilType.LOAMY) && temperatureC in 22.0..39.0) {
            results.add(
                CropRecommendation(
                    cropNameEn = "Groundnut (TMV / VRI Varieties)",
                    cropNameTa = "நிலக்கடலை (TMV / VRI ரகங்கள்)",
                    suitabilityScore = if (water == WaterAvailability.MODERATE_BOREWELL || water == WaterAvailability.RAINFED_LIMITED) 92 else 78,
                    durationDays = "100–115 days",
                    reasoning = "Well-drained ${soil.labelEn} aids peg penetration and pod formation. Moderate moisture (${rainfallProbabilityPct}% rain chance) prevents root rot.",
                    advisoryNote = "Apply gypsum at flowering stage (40–45 days) for better pod filling."
                )
            )
        }

        // 4. Millets (Pearl Millet / Finger Millet / Sorghum)
        if (water == WaterAvailability.RAINFED_LIMITED || temperatureC >= 34.0) {
            results.add(
                CropRecommendation(
                    cropNameEn = "Millets (Ragi / Cumbu / Cholam)",
                    cropNameTa = "சிறுதானியங்கள் (கேழ்வரகு / கம்பு / சோளம்)",
                    suitabilityScore = if (water == WaterAvailability.RAINFED_LIMITED) 94 else 82,
                    durationDays = "85–105 days",
                    reasoning = "Drought-resilient millets thrive at ${temperatureC.toInt()}°C with limited irrigation (${water.labelEn}) and low rainfall probability (${rainfallProbabilityPct}%).",
                    advisoryNote = "Low water footprint crop; well suited for dryland clusters in Tamil Nadu."
                )
            )
        }

        // 5. Vegetables (Tomato, Brinjal, Okra)
        if (water != WaterAvailability.RAINFED_LIMITED && temperatureC <= 37.5) {
            results.add(
                CropRecommendation(
                    cropNameEn = "Vegetables (Tomato, Brinjal, Bhendi)",
                    cropNameTa = "காய்கறிகள் (தக்காளி, கத்திரிக்காய், வெண்டைக்காய்)",
                    suitabilityScore = if (soil == SoilType.RED || soil == SoilType.LOAMY) 89 else 80,
                    durationDays = "60–110 days",
                    reasoning = "${water.labelEn} irrigation with ${temperatureC.toInt()}°C supports continuous harvest cycles and direct farm-to-customer sales on VAYALX.",
                    advisoryNote = "Use drip fertigation and mulching to conserve moisture and keep fruit clean."
                )
            )
        }

        // 6. Turmeric / Spices (Erode / Salem / Delta belts)
        if ((soil == SoilType.RED || soil == SoilType.ALLUVIAL || soil == SoilType.LOAMY) &&
            water == WaterAvailability.MODERATE_BOREWELL &&
            (season == TamilNaduSeason.KURUVAI || season == TamilNaduSeason.SAMBA)
        ) {
            results.add(
                CropRecommendation(
                    cropNameEn = "Turmeric / Chilli",
                    cropNameTa = "மஞ்சள் / மிளகாய்",
                    suitabilityScore = 87,
                    durationDays = "180–240 days (Turmeric) / 120 days (Chilli)",
                    reasoning = "Well-drained ${soil.labelEn} paired with controlled ${water.labelEn} irrigation matches Tamil Nadu's prime spice cultivation conditions.",
                    advisoryNote = "Use raised beds to protect rhizomes during heavy monsoon spells."
                )
            )
        }

        // 7. Cotton / Maize for Black Soil
        if (soil == SoilType.BLACK) {
            results.add(
                CropRecommendation(
                    cropNameEn = "Maize / Cotton",
                    cropNameTa = "மக்காச்சோளம் / பருத்தி",
                    suitabilityScore = 88,
                    durationDays = "95–150 days",
                    reasoning = "${soil.labelEn} provides high moisture retention and clay-mineral fertility suited for deep-rooted crops during ${season.labelEn}.",
                    advisoryNote = "Monitor humidity and rainfall (${rainfallProbabilityPct}%) for timely pest scouting."
                )
            )
        }

        // Always provide at least one short-cycle greens recommendation
        results.add(
            CropRecommendation(
                cropNameEn = "Leafy Greens (Keerai Varieties)",
                cropNameTa = "கீரை வகைகள் (அரைக்கீரை / சிறுகீரை)",
                suitabilityScore = if (water == WaterAvailability.RAINFED_LIMITED) 70 else 85,
                durationDays = "25–35 days",
                reasoning = "Rapid turnaround crop that adapts across ${soil.labelEn} at ${temperatureC.toInt()}°C with steady urban customer demand.",
                advisoryNote = "Harvest early morning for maximum freshness prior to delivery pickup."
            )
        )

        return results.distinctBy { it.cropNameEn }.sortedByDescending { it.suitabilityScore }.take(5)
    }
}
