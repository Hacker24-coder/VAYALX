package com.example.ui.i18n

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.languageDataStore by preferencesDataStore(name = "vayalx_preferences")

enum class AppLanguage(val code: String, val shortLabel: String, val nativeName: String) {
    ENGLISH("en", "EN", "English"),
    TAMIL("ta", "தமிழ்", "தமிழ்");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}

class LanguagePreferences(private val context: Context) {
    private val keyLanguage = stringPreferencesKey("app_language")

    val languageFlow: Flow<AppLanguage> = context.languageDataStore.data.map { prefs ->
        AppLanguage.fromCode(prefs[keyLanguage])
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.languageDataStore.edit { prefs ->
            prefs[keyLanguage] = language.code
        }
    }
}

@Immutable
data class VayalxStrings(
    val language: AppLanguage,
    val appName: String,
    val tagline: String,
    val signInWithGoogle: String,
    val registerSubtitle: String,
    val selectOccupation: String,
    val permanentLockTitle: String,
    val permanentLockWarning: String,
    val confirmAndCreate: String,
    val farmer: String,
    val customer: String,
    val deliveryPartner: String,
    val administrator: String,
    val dashboard: String,
    val products: String,
    val orders: String,
    val weather: String,
    val schemesHeader: String,
    val earnings: String,
    val profile: String,
    val marketplace: String,
    val cart: String,
    val assignments: String,
    val activeDeliveries: String,
    val verification: String,
    val governance: String,
    val auditLogs: String,
    val verifiedBadge: String,
    val pendingVerification: String,
    val rejectedVerification: String,
    val signOut: String,
    val retry: String,
    val loading: String,
    val productSubtotal100Notice: String,
    val deliveryAllocationLabel: String,
    val wholeKgOnlyNotice: String,
    val notificationsTitle: String,
    val complaintsTitle: String,
    val saveChanges: String,
    val cancel: String
)

fun stringsFor(language: AppLanguage): VayalxStrings = when (language) {
    AppLanguage.ENGLISH -> VayalxStrings(
        language = AppLanguage.ENGLISH,
        appName = "VAYALX",
        tagline = "Smart Farming. Direct Connections.",
        signInWithGoogle = "Continue with Google",
        registerSubtitle = "Direct agricultural ecosystem for Tamil Nadu farmers, buyers, and delivery partners.",
        selectOccupation = "Select Your Permanent Occupation",
        permanentLockTitle = "Permanent Account Role Lock",
        permanentLockWarning = "Once created, your selected occupation is permanently locked to your account in the VAYALX backend. You cannot switch roles later—even after logging out, clearing data, or reinstalling the app.",
        confirmAndCreate = "Confirm Permanent Role & Create Account",
        farmer = "Farmer",
        customer = "Customer",
        deliveryPartner = "Delivery Partner",
        administrator = "Administrator",
        dashboard = "Dashboard",
        products = "Products",
        orders = "Orders",
        weather = "Weather & Crops",
        schemesHeader = "Government Schemes | அரசுத் திட்டங்கள்",
        earnings = "Earnings",
        profile = "Profile",
        marketplace = "Marketplace",
        cart = "Cart",
        assignments = "Available",
        activeDeliveries = "Active",
        verification = "Verifications",
        governance = "Control",
        auditLogs = "Audit Logs",
        verifiedBadge = "Verified",
        pendingVerification = "Pending Verification",
        rejectedVerification = "Verification Rejected",
        signOut = "Sign Out",
        retry = "Retry",
        loading = "Loading...",
        productSubtotal100Notice = "Farmers receive 100% of product subtotal. Delivery allocation is tracked separately.",
        deliveryAllocationLabel = "Delivery Allocation",
        wholeKgOnlyNotice = "Whole-kilogram quantities only (minimum 1 kg).",
        notificationsTitle = "Notifications",
        complaintsTitle = "Complaints & Support",
        saveChanges = "Save Changes",
        cancel = "Cancel"
    )

    AppLanguage.TAMIL -> VayalxStrings(
        language = AppLanguage.TAMIL,
        appName = "VAYALX",
        tagline = "ஸ்மார்ட் விவசாயம். நேரடி இணைப்பு.",
        signInWithGoogle = "Google மூலம் தொடரவும்",
        registerSubtitle = "தமிழ்நாடு விவசாயிகள், வாடிக்கையாளர்கள் மற்றும் விநியோக கூட்டாளர்களுக்கான நேரடி வேளாண் தளம்.",
        selectOccupation = "உங்கள் நிரந்தர கணக்கு வகையைத் தேர்ந்தெடுக்கவும்",
        permanentLockTitle = "நிரந்தர தொழில் பூட்டு உறுதிப்படுத்தல்",
        permanentLockWarning = "கணக்கு உருவாக்கப்பட்ட பிறகு, நீங்கள் தேர்ந்தெடுத்த தொழில் நிரந்தரமாகப் பூட்டப்படும். வெளியேறினாலும் அல்லது செயலியை மீண்டும் நிறுவினாலும் கணக்கு வகையை மாற்ற முடியாது.",
        confirmAndCreate = "நிரந்தர கணக்கை உறுதிப்படுத்தி உருவாக்கவும்",
        farmer = "விவசாயி",
        customer = "வாடிக்கையாளர்",
        deliveryPartner = "விநியோக கூட்டாளர்",
        administrator = "நிர்வாகி",
        dashboard = "முகப்பு",
        products = "பொருட்கள்",
        orders = "ஆர்டர்கள்",
        weather = "வானிலை & பயிர்",
        schemesHeader = "Government Schemes | அரசுத் திட்டங்கள்",
        earnings = "வருமானம்",
        profile = "சுயவிவரம்",
        marketplace = "சந்தை",
        cart = "கூடை",
        assignments = "கிடைப்பவை",
        activeDeliveries = "நடைபெறுபவை",
        verification = "சரிபார்ப்பு",
        governance = "நிர்வாகம்",
        auditLogs = "தணிக்கை பதிவு",
        verifiedBadge = "சரிபார்க்கப்பட்டது",
        pendingVerification = "சரிபார்ப்பு நிலுவையில்",
        rejectedVerification = "சரிபார்ப்பு நிராகரிக்கப்பட்டது",
        signOut = "வெளியேறு",
        retry = "மீண்டும் முயற்சி",
        loading = "ஏற்றுகிறது...",
        productSubtotal100Notice = "விவசாயிகளுக்கு பொருள் தொகையில் 100% வழங்கப்படும். விநியோகக் கட்டணம் தனியாகப் பதிவு செய்யப்படும்.",
        deliveryAllocationLabel = "விநியோகக் கட்டணம்",
        wholeKgOnlyNotice = "முழு கிலோ அளவுகள் மட்டுமே அனுமதிக்கப்படும் (குறைந்தபட்சம் 1 கிலோ).",
        notificationsTitle = "அறிவிப்புகள்",
        complaintsTitle = "புகார்கள் & உதவி",
        saveChanges = "சேமிக்கவும்",
        cancel = "ரத்து செய்"
    )
}

val LocalVayalxStrings = staticCompositionLocalOf { stringsFor(AppLanguage.ENGLISH) }

@Composable
fun vayalxStrings(): VayalxStrings = LocalVayalxStrings.current
