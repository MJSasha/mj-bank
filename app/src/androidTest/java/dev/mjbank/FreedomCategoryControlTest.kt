package dev.mjbank

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test

class FreedomCategoryControlTest {
    @get:Rule val compose = createComposeRule()

    @Test fun historySuggestionCanBeChangedOrCleared() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val uncategorized = context.getString(R.string.uncategorized)
        val choice = mutableStateOf(FreedomCategoryChoice("meal", FreedomCategorySource.History))
        compose.setContent {
            BankTheme("dark") {
                FreedomCategoryControl(choice.value, mapOf("meal" to "Eating out", "shop" to "Groceries"), enabled = true) {
                    choice.value = FreedomCategoryChoice(it, FreedomCategorySource.Manual)
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.merchant_history)).assertIsDisplayed()
        compose.onNodeWithText("Eating out").performClick()
        compose.onNodeWithText("Groceries").performClick()
        compose.onNodeWithText("Groceries").assertIsDisplayed()
        compose.onNodeWithText("Groceries").performClick()
        compose.onNodeWithText(uncategorized).performClick()
        compose.onNodeWithText(uncategorized).assertIsDisplayed()
    }
}
