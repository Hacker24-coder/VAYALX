package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.runtime.mutableStateOf
import com.example.domain.model.Product
import com.example.ui.auth.PermanentOccupationOnboardingScreen
import com.example.ui.components.SwiggyCategoryBubbleItem
import com.example.ui.components.SwiggyCategoryBubbleStrip
import com.example.ui.components.SwiggyFloatingCartBar
import com.example.ui.components.VayalxAccountActionSection
import com.example.ui.components.ZeptoCustomerProductCard
import com.example.ui.customer.OrderConfirmationCartView
import com.example.ui.customer.OrderConfirmationSummary
import com.example.ui.farmer.ComplaintSubmissionDialog
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalVayalxStrings
import com.example.ui.i18n.stringsFor
import com.example.ui.theme.VayalxAppThemeMode
import com.example.ui.theme.VayalxTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VayalxQaRegressionRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun customerProductCard_addIncrementDecrement_neverTriggersDetailDialog() {
        val sampleProduct = Product(
            id = "prod_tomato_1",
            farmerId = "farmer_1",
            farmerName = "Selvam Farms",
            name = "Country Tomatoes",
            category = "VEGETABLES",
            pricePerKg = 45.0,
            availableKg = 3,
            district = "Thanjavur"
        )
        var qty by mutableIntStateOf(0)
        var detailClicks = 0

        composeTestRule.setContent {
            VayalxTheme(themeMode = VayalxAppThemeMode.WHITE) {
                CompositionLocalProvider(LocalVayalxStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    ZeptoCustomerProductCard(
                        product = sampleProduct,
                        cartQtyKg = qty,
                        onCardClick = { detailClicks += 1 },
                        onIncrementKg = { if (qty < sampleProduct.availableKg) qty += 1 },
                        onDecrementKg = { if (qty > 0) qty -= 1 }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Tap ADD -> becomes 1 kg without opening product detail dialog
        composeTestRule.onNodeWithTag("add_product_prod_tomato_1").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, qty)
        assertEquals(0, detailClicks)
        composeTestRule.onNodeWithText("1 kg").assertIsDisplayed()

        // Tap +1 twice up to stock cap (3 kg)
        composeTestRule.onNodeWithTag("inc_product_prod_tomato_1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("inc_product_prod_tomato_1").performClick()
        composeTestRule.waitForIdle()
        assertEquals(3, qty)
        assertEquals(0, detailClicks)
        composeTestRule.onNodeWithText("3 kg").assertIsDisplayed()

        // Tap -1 -> drops to 2 kg, still never triggers card detail click
        composeTestRule.onNodeWithTag("dec_product_prod_tomato_1").performClick()
        composeTestRule.waitForIdle()
        assertEquals(2, qty)
        assertEquals(0, detailClicks)
    }

    @Test
    fun orderConfirmationCartView_displaysEscrowSplitAndTriggersButtons() {
        var tracked = false
        var continued = false
        val summary = OrderConfirmationSummary(
            orderId = "ord987654321",
            itemCount = 2,
            totalKg = 4,
            farmerSubtotal = 240.0,
            deliveryAllocation = 4.0,
            grandTotal = 244.0,
            deliveryAddress = "14 Gandhi Road, Thanjavur 613001",
            paymentStatus = com.example.domain.model.PaymentStatus.AWAITING_VERIFICATION
        )

        composeTestRule.setContent {
            VayalxTheme(themeMode = VayalxAppThemeMode.WHITE) {
                CompositionLocalProvider(LocalVayalxStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    OrderConfirmationCartView(
                        summary = summary,
                        onTrackOrders = { tracked = true },
                        onContinueShopping = { continued = true }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("order_confirmation_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Order Confirmed").assertIsDisplayed()
        composeTestRule.onNodeWithText("Order #ord98765").assertIsDisplayed()
        composeTestRule.onNodeWithText("ESCROW HELD").assertIsDisplayed()

        composeTestRule.onNodeWithTag("confirmation_track_order_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(tracked)

        composeTestRule.onNodeWithTag("confirmation_continue_shopping_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(continued)
    }

    @Test
    fun deleteMyAccount_requiresDoubleConfirmationBeforeErasing() {
        var deleteInvoked = false
        var logOutInvoked = false

        composeTestRule.setContent {
            VayalxTheme(themeMode = VayalxAppThemeMode.BLACK) {
                CompositionLocalProvider(LocalVayalxStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    VayalxAccountActionSection(
                        deleteBusy = false,
                        onConfirmDeleteMyData = { deleteInvoked = true },
                        onLogOut = { logOutInvoked = true },
                        logOutTestTag = "test_logout_button"
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Tap Delete My Account -> 1st "Are you sure?" dialog appears; deletion not yet triggered
        composeTestRule.onNodeWithTag("delete_my_account_button").performClick()
        composeTestRule.waitForIdle()
        assertFalse(deleteInvoked)
        composeTestRule.onNodeWithText("Are you sure?").assertIsDisplayed()

        // Confirm step 1 -> 2nd "Are you sure?" dialog appears; deletion still not triggered
        composeTestRule.onNodeWithTag("confirm_delete_step_1_button").performClick()
        composeTestRule.waitForIdle()
        assertFalse(deleteInvoked)
        composeTestRule.onNodeWithTag("confirm_delete_step_2_button").assertIsDisplayed()

        // Confirm step 2 -> now deletion callback fires
        composeTestRule.onNodeWithTag("confirm_delete_step_2_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(deleteInvoked)

        // Log Out button below remains functional
        composeTestRule.onNodeWithTag("test_logout_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(logOutInvoked)
    }

    @Test
    fun onboarding_validates10DigitPhoneAndGatesRealOtpAndHidesAdministrator() {
        composeTestRule.setContent {
            VayalxTheme(themeMode = VayalxAppThemeMode.WHITE) {
                CompositionLocalProvider(LocalVayalxStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    PermanentOccupationOnboardingScreen(
                        signedInEmail = "buyer@example.com",
                        signedInDisplayName = "Arun Kumar",
                        isEmailVerified = true,
                        busy = false,
                        errorMessage = null,
                        language = AppLanguage.ENGLISH,
                        onLanguageChange = {},
                        onSubmitRegistration = { _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
                        onSignOut = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Enter short 8-digit phone -> blocked with 10-digit error
        composeTestRule.onNodeWithTag("register_phone_input").performTextInput("98765432")
        composeTestRule.onNodeWithTag("onboarding_next_step_1").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Please enter a valid mobile number (at least 10 digits).").assertIsDisplayed()

        // Add 2 more digits -> advances to Real OTP Verification step (Phone SMS OR Email ID, either compulsory)
        composeTestRule.onNodeWithTag("register_phone_input").performTextInput("10")
        composeTestRule.onNodeWithTag("onboarding_next_step_1").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        // Continue to Occupation is disabled until EITHER Phone SMS OTP OR Email ID is verified
        composeTestRule.onNodeWithTag("onboarding_next_step_otp").performScrollTo().assertIsNotEnabled()
        composeTestRule.onNodeWithTag("otp_channel_phone").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("otp_channel_email").performScrollTo().assertIsDisplayed()

        // Switch to Email ID channel -> verified Google email allows direct progression without sending SMS OTP
        composeTestRule.onNodeWithTag("otp_channel_email").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("proceed_verified_email_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        // Now Continue to Occupation is enabled and opens Step 2
        composeTestRule.onNodeWithTag("onboarding_next_step_otp").performScrollTo().assertIsEnabled().performClick()
        composeTestRule.waitForIdle()

        // Administrator role option must not exist during onboarding
        assertEquals(0, composeTestRule.onAllNodesWithText("Administrator").fetchSemanticsNodes().size)
    }

    @Test
    fun complaintDialog_showsInlineErrorOnShortSubmissionInsteadOfSilentNoOp() {
        var submitted = false

        composeTestRule.setContent {
            VayalxTheme(themeMode = VayalxAppThemeMode.WHITE) {
                CompositionLocalProvider(LocalVayalxStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    ComplaintSubmissionDialog(
                        onDismiss = {},
                        onSubmit = { _, _ -> submitted = true }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Tap Submit with empty fields -> shows validation error, does not call onSubmit
        composeTestRule.onNodeWithText("Submit").performClick()
        composeTestRule.waitForIdle()
        assertFalse(submitted)
        composeTestRule.onNodeWithText("Please enter a subject (at least 3 characters).").assertIsDisplayed()
    }

    @Test
    fun swiggyFloatingCartBar_displaysSummaryAndOpensCartOnTap() {
        var viewCartClicks = 0
        composeTestRule.setContent {
            VayalxTheme(themeMode = VayalxAppThemeMode.WHITE) {
                SwiggyFloatingCartBar(
                    visible = true,
                    itemCount = 2,
                    totalKg = 5,
                    grandTotalInr = 325.0,
                    onViewCart = { viewCartClicks += 1 }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("floating_view_cart_bar").assertIsDisplayed()
        composeTestRule.onNodeWithText("2 Items · 5 kg").assertIsDisplayed()
        composeTestRule.onNodeWithText("View Cart").assertIsDisplayed()

        composeTestRule.onNodeWithTag("floating_view_cart_bar").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, viewCartClicks)
    }

    @Test
    fun swiggyCategoryBubbleStrip_selectsCategoryCleanly() {
        var selected by mutableStateOf("ALL")
        val bubbles = listOf(
            SwiggyCategoryBubbleItem("ALL", "All", Icons.Outlined.GridView),
            SwiggyCategoryBubbleItem("NEARBY", "Nearby", Icons.Outlined.LocationOn),
            SwiggyCategoryBubbleItem("VEGETABLES", "Vegetables", Icons.Outlined.Eco)
        )

        composeTestRule.setContent {
            VayalxTheme(themeMode = VayalxAppThemeMode.BLACK) {
                SwiggyCategoryBubbleStrip(
                    items = bubbles,
                    selectedKey = selected,
                    onSelect = { selected = it }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("category_bubble_vegetables").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals("VEGETABLES", selected)

        composeTestRule.onNodeWithTag("category_bubble_nearby").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals("NEARBY", selected)
    }
}
