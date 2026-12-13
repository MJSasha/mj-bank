package dev.mjbank

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class FreedomCategoryControlTest {
    @get:Rule val compose = createComposeRule()

    @Test fun historySuggestionCanBeChangedOrCleared() {
        val choice = mutableStateOf(FreedomCategoryChoice("meal", FreedomCategorySource.History))
        compose.setContent {
            BankTheme("dark") {
                FreedomCategoryControl(choice.value, mapOf("meal" to "Eating out", "shop" to "Groceries"), enabled = true) {
                    choice.value = FreedomCategoryChoice(it, FreedomCategorySource.Manual)
                }
            }
        }
        compose.onNodeWithText("По истории этого магазина").assertIsDisplayed()
        compose.onNodeWithText("Eating out").performClick()
        compose.onNodeWithText("Groceries").performClick()
        compose.onNodeWithText("Groceries").assertIsDisplayed()
        compose.onNodeWithText("Groceries").performClick()
        compose.onNodeWithText("Без категории").performClick()
        compose.onNodeWithText("Без категории").assertIsDisplayed()
    }
}
