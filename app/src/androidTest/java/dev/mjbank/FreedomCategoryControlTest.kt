package dev.mjbank

import android.content.ContextWrapper
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class FreedomCategoryControlTest {
    @get:Rule val compose = createComposeRule()

    private val catalog = mapOf(
        "meal" to ZenCategory("Eating out", icon = "1002_diningroom", color = 0xffd68d59.toInt()),
        "shop" to ZenCategory("Groceries", parentId = "meal", icon = "1001_bunch_ingredients", color = 0xff6fab7e.toInt()),
    )

    @Test fun historySuggestionCanBeChangedOrCleared() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val uncategorized = context.getString(R.string.uncategorized)
        val choice = mutableStateOf(FreedomCategoryChoice("meal", FreedomCategorySource.History))
        compose.setContent {
            BankTheme("dark") {
                FreedomCategoryControl(choice.value, catalog, enabled = true) {
                    choice.value = FreedomCategoryChoice(it, FreedomCategorySource.Manual)
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.merchant_history)).assertIsDisplayed()
        compose.onNodeWithText("Eating out").performClick()
        compose.onNodeWithText(context.getString(R.string.search_categories)).performTextInput("grocer")
        compose.onNodeWithText("Groceries").performClick()
        compose.onNodeWithText("Groceries").assertIsDisplayed()
        compose.onNodeWithText("Groceries").performClick()
        compose.onNodeWithText(uncategorized).performClick()
        compose.onNodeWithText(uncategorized).assertIsDisplayed()
    }

    @Test fun manualChoiceSurvivesReopeningWithoutCategoriesLoaded() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val prefsName = "freedom_review_category_test"
        val context = object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(prefsName, mode)
        }
        val purchase = FreedomPurchase("test-purchase", "Test", FreedomAmount(BigDecimal.TEN, "KZT"), 0, LocalDate.now())
        val suggestion = FreedomCategoryChoice("meal", FreedomCategorySource.History)
        base.deleteSharedPreferences(prefsName)
        try {
            val inbox = FreedomInbox(context)
            inbox.capture(purchase)
            fun reopenChoice() = FreedomInbox(context).pending().single().reviewCategory
            assertNull(reopenChoice())

            val choice = mutableStateOf(suggestion)
            val categories = mutableStateOf(catalog)
            compose.setContent {
                BankTheme("dark") {
                    FreedomCategoryControl(choice.value, categories.value, enabled = true) { id ->
                        inbox.setReviewCategory(purchase.id, id, catalog[id]?.title)
                        choice.value = requireNotNull(reopenChoice())
                    }
                }
            }
            compose.onNodeWithText("Eating out").performClick()
            compose.onNodeWithText("Groceries").performClick()
            assertEquals(FreedomCategoryChoice("shop", FreedomCategorySource.Manual, "Groceries"), reopenChoice())
            compose.runOnIdle {
                categories.value = emptyMap()
                choice.value = requireNotNull(reopenChoice())
            }
            compose.onNodeWithText("Groceries").assertIsDisplayed()

            compose.runOnIdle { categories.value = catalog }
            compose.onNodeWithText("Groceries").performClick()
            val uncategorized = base.getString(R.string.uncategorized)
            compose.onNodeWithText(uncategorized).performClick()
            assertEquals(FreedomCategoryChoice(null, FreedomCategorySource.Manual), reopenChoice())
            compose.onNodeWithText(uncategorized).assertIsDisplayed()
        } finally {
            base.deleteSharedPreferences(prefsName)
        }
    }
}
