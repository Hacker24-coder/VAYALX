package com.example

import com.example.data.catalog.OfficialSchemesCatalog
import com.example.domain.model.BOOTSTRAPPED_ADMIN_EMAIL
import com.example.domain.model.TamilNaduDistricts
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExampleRobolectricTest {

    @Test
    fun `app name and firestore named database id are configured in Android resources`() {
        val stringsXml = File("src/main/res/values/strings.xml").readText()
        assertTrue(stringsXml.contains("<string name=\"app_name\">VAYALX</string>"))

        val firebaseConfigXml = File("src/main/res/values/firebase_applet_config.xml").readText()
        assertTrue(firebaseConfigXml.contains("ai-studio-android-vayalx-"))
    }

    @Test
    fun `bilingual English and Tamil strings include required Government Schemes title`() {
        val en = stringsFor(AppLanguage.ENGLISH)
        val ta = stringsFor(AppLanguage.TAMIL)
        assertEquals("Government Schemes | அரசுத் திட்டங்கள்", en.schemesHeader)
        assertEquals("Government Schemes | அரசுத் திட்டங்கள்", ta.schemesHeader)
        assertTrue(en.tagline.contains("Smart Farming"))
        assertTrue(ta.tagline.isNotBlank())
    }

    @Test
    fun `official government schemes catalog uses exclusively verified https gov_in sources`() {
        assertTrue(OfficialSchemesCatalog.officialSchemes.size >= 5)
        OfficialSchemesCatalog.officialSchemes.forEach { scheme ->
            assertTrue("Scheme ${scheme.id} must use https://", scheme.officialWebsite.startsWith("https://"))
            assertTrue("Scheme ${scheme.id} must use .gov.in domain", scheme.officialWebsite.contains(".gov.in"))
            assertTrue(scheme.nameTa.isNotBlank())
            assertTrue(scheme.sourceDepartment.isNotBlank())
        }
    }

    @Test
    fun `Tamil Nadu district catalog and all four pre-authorized admin emails are configured`() {
        assertTrue(TamilNaduDistricts.all.size >= 10)
        assertEquals("Thanjavur", TamilNaduDistricts.findOrDefault("Thanjavur").name)
        assertEquals(4, com.example.domain.model.PRE_AUTHORIZED_ADMIN_EMAILS.size)
        assertTrue(com.example.domain.model.isPreAuthorizedAdminEmail("Dhiyanesh.earth@gmail.com"))
        assertTrue(com.example.domain.model.isPreAuthorizedAdminEmail("dhiyanesh.earth@gmail.com"))
        assertTrue(com.example.domain.model.isPreAuthorizedAdminEmail("pasupathiraja2019@gmail.com"))
        assertTrue(com.example.domain.model.isPreAuthorizedAdminEmail("hsaravanan.mks2409@gmail.com"))
        assertTrue(com.example.domain.model.isPreAuthorizedAdminEmail("yashmahesh1804@gmail.com"))
        assertTrue(com.example.domain.model.isPreAuthorizedAdminEmail("YashMahesh1804@gmail.com"))
        assertTrue(!com.example.domain.model.isPreAuthorizedAdminEmail("random.user@gmail.com"))
    }
}
