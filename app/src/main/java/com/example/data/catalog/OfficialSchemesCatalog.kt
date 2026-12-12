package com.example.data.catalog

import com.example.domain.model.GovernmentScheme

/**
 * Verified official Central Government & Tamil Nadu Government agricultural schemes.
 * Sources strictly restricted to official .gov.in portals. No fabricated deadlines or benefits.
 */
object OfficialSchemesCatalog {

    val officialSchemes: List<GovernmentScheme> = listOf(
        GovernmentScheme(
            id = "scheme_pm_kisan",
            nameEn = "PM-KISAN (Pradhan Mantri Kisan Samman Nidhi)",
            nameTa = "பிரதம மந்திரி கிசான் சம்மான் நிதி (PM-KISAN)",
            level = "CENTRAL",
            description = "Central sector direct income support scheme transferring annual financial assistance directly into bank accounts of eligible landholding farmer families.",
            eligibility = "Landholding farmer families with cultivable land records as per state revenue records, subject to official exclusion criteria.",
            benefits = "₹6,000 per year transferred in three equal ₹2,000 installments via Direct Benefit Transfer (DBT).",
            requiredDocuments = "Aadhaar Card, Landholding / Patta-Chitta records, Aadhaar-seeded Bank Account, e-KYC completion.",
            applicationInstructions = "Register online at pmkisan.gov.in via Farmers Corner or visit your nearest Common Service Centre (CSC) / Village Administrative Officer.",
            officialWebsite = "https://pmkisan.gov.in",
            deadline = "Ongoing (check portal for installment e-KYC cutoff)",
            sourceDepartment = "Department of Agriculture & Farmers Welfare, Govt. of India",
            lastVerifiedDate = "2026-12-01"
        ),
        GovernmentScheme(
            id = "scheme_pmfby",
            nameEn = "PMFBY (Pradhan Mantri Fasal Bima Yojana)",
            nameTa = "பிரதம மந்திரி பயிர் காப்பீட்டுத் திட்டம் (PMFBY)",
            level = "CENTRAL",
            description = "Comprehensive crop insurance protecting farmers against pre-sowing, standing crop, and post-harvest losses caused by natural calamities, pests, and diseases.",
            eligibility = "All farmers including sharecroppers and tenant farmers growing notified crops in notified Tamil Nadu areas.",
            benefits = "Subsidized farmer premium (maximum 2% Kharif, 1.5% Rabi, 5% commercial/horticultural crops) with remaining premium shared by Central and State governments.",
            requiredDocuments = "Aadhaar Card, Adangal / Sowing Certificate, Patta/Chitta, Bank Passbook.",
            applicationInstructions = "Enroll via pmfby.gov.in, Primary Agricultural Cooperative Credit Societies (PACCS), commercial banks, or CSC centers before seasonal cut-off dates.",
            officialWebsite = "https://pmfby.gov.in",
            deadline = "Seasonal crop-wise cut-off published on pmfby.gov.in",
            sourceDepartment = "Ministry of Agriculture & Farmers Welfare, Govt. of India",
            lastVerifiedDate = "2026-12-01"
        ),
        GovernmentScheme(
            id = "scheme_kaviadp_tn",
            nameEn = "Kalaignarin All Village Integrated Agricultural Development Programme (KAVIADP)",
            nameTa = "கலைஞரின் அனைத்து கிராம ஒருங்கிணைந்த வேளாண் வளர்ச்சித் திட்டம்",
            level = "TAMIL_NADU",
            description = "Flagship Tamil Nadu multi-departmental rural agriculture programme bringing fallow lands under cultivation, expanding water resources, and supplying inputs across village panchayats.",
            eligibility = "Farmers residing in village panchayats selected under the phased KAVIADP cycle in Tamil Nadu, with priority for small, marginal, and SC/ST farmers.",
            benefits = "Subsidized solar/borewell water clusters, farm ponds, desilting irrigation channels, coconut seedlings, fruit saplings, vegetable seed kits, and farm implements.",
            requiredDocuments = "Aadhaar Card, Patta/Chitta, Adangal, Bank Account details, Farmer Registration on TN-AGRISNET.",
            applicationInstructions = "Apply through the TN-AGRISNET portal or contact the Block Agricultural Extension Centre (Assistant Director of Agriculture).",
            officialWebsite = "https://www.tnagrisnet.tn.gov.in",
            deadline = "Village-wise annual schedule announced via TN-AGRISNET",
            sourceDepartment = "Department of Agriculture & Farmers Welfare, Govt. of Tamil Nadu",
            lastVerifiedDate = "2026-12-01"
        ),
        GovernmentScheme(
            id = "scheme_tn_agrisnet",
            nameEn = "TN-AGRISNET & Uzhavar Subsidies",
            nameTa = "தமிழ்நாடு வேளாண் வலைதளம் (TN-AGRISNET) மானியத் திட்டங்கள்",
            level = "TAMIL_NADU",
            description = "Official e-governance portal of the Tamil Nadu Agriculture Department offering seed, fertilizer, farm mechanization, micro-irrigation, and direct procurement updates.",
            eligibility = "Registered farmers of Tamil Nadu with valid land or lease documentation.",
            benefits = "Transparent online registration for state agricultural subsidies, certified seeds, bio-fertilizers, and district agromet advisories.",
            requiredDocuments = "Aadhaar Card, Chitta/Adangal, Bank Passbook, Passport photo.",
            applicationInstructions = "Register under Farmers Corner on tnagrisnet.tn.gov.in or via Uzhavar mobile services at block agriculture offices.",
            officialWebsite = "https://www.tnagrisnet.tn.gov.in",
            deadline = "Scheme-specific timelines on official portal",
            sourceDepartment = "Department of Agriculture, Government of Tamil Nadu",
            lastVerifiedDate = "2026-12-01"
        ),
        GovernmentScheme(
            id = "scheme_tn_horticulture",
            nameEn = "Tamil Nadu Horticulture & Micro-Irrigation Subsidy",
            nameTa = "தமிழ்நாடு தோட்டக்கலை & நுண்ணீர் பாசன மானியத் திட்டம்",
            level = "TAMIL_NADU",
            description = "State and centrally assisted programme supporting drip/sprinkler micro-irrigation, shade-net houses, vegetable/fruit area expansion, and precision farming in Tamil Nadu.",
            eligibility = "Small, marginal, and other horticulture farmers in Tamil Nadu with eligible water source and land records.",
            benefits = "Up to 100% subsidy for small & marginal farmers and 75% for other farmers on approved micro-irrigation systems (subject to official norms).",
            requiredDocuments = "Aadhaar Card, Patta, Chitta, Adangal, Field Measurement Book (FMB) sketch, Water source proof, Bank Passbook.",
            applicationInstructions = "Register online through the Tamil Nadu Horticulture department portal or visit the Block Horticulture Office.",
            officialWebsite = "https://tnhorticulture.tn.gov.in",
            deadline = "Subject to annual district allocation",
            sourceDepartment = "Department of Horticulture & Plantation Crops, Govt. of Tamil Nadu",
            lastVerifiedDate = "2026-12-01"
        ),
        GovernmentScheme(
            id = "scheme_soil_health",
            nameEn = "Soil Health Card Scheme",
            nameTa = "மண் வள அட்டைத் திட்டம்",
            level = "CENTRAL",
            description = "Provides farmers with periodic soil nutrient status reports and crop-specific fertilizer recommendations to improve soil fertility and reduce input costs.",
            eligibility = "All landholding farmers across India.",
            benefits = "Free or subsidized laboratory soil testing covering 12 parameters (N, P, K, pH, EC, OC, micronutrients) and tailored dosage advice.",
            requiredDocuments = "Farmer Aadhaar / Mobile Number and Village Survey Number.",
            applicationInstructions = "Submit soil sample through your local Agriculture Extension Centre or download existing cards from soilhealth.dac.gov.in.",
            officialWebsite = "https://soilhealth.dac.gov.in",
            deadline = "Continuous nationwide cycle",
            sourceDepartment = "Department of Agriculture & Farmers Welfare, Govt. of India",
            lastVerifiedDate = "2026-12-01"
        ),
        GovernmentScheme(
            id = "scheme_enam",
            nameEn = "e-NAM (National Agriculture Market)",
            nameTa = "தேசிய வேளாண் சந்தை (e-NAM)",
            level = "CENTRAL",
            description = "Pan-India electronic trading portal networking regulated APMC / Tamil Nadu Regulated Markets for transparent online bidding and better price discovery.",
            eligibility = "Farmers selling notified agricultural commodities at e-NAM integrated regulated markets.",
            benefits = "Transparent electronic auction, assaying support, and direct online bank settlement.",
            requiredDocuments = "Aadhaar Card, Bank Account details with IFSC, Mobile Number.",
            applicationInstructions = "Register online at enam.gov.in or at your nearest e-NAM enabled Tamil Nadu Regulated Market.",
            officialWebsite = "https://www.enam.gov.in",
            deadline = "Open registration year-round",
            sourceDepartment = "Small Farmers' Agribusiness Consortium (SFAC), Govt. of India",
            lastVerifiedDate = "2026-12-01"
        )
    )
}
