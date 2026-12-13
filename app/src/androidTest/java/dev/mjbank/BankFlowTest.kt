package dev.mjbank

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class BankFlowTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    @Test fun emptySearchPortfolioAndArchive() {
        val device = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            device.executeShellCommand("pm grant dev.mjbank android.permission.POST_NOTIFICATIONS").close()
        }
        app.waitUntil(8_000) { app.onAllNodesWithText("Мои вклады").fetchSemanticsNodes().isNotEmpty() }
        app.waitUntil(8_000) { app.onAllNodesWithTag("startup-banner").fetchSemanticsNodes().isEmpty() }
        app.onNodeWithText("Добавьте первый вклад").assertIsDisplayed()
        app.onNodeWithTag("bottom-navigation").performTouchInput { swipeLeft(width * .8f, width * .2f) }
        app.waitUntil(4_000) { app.onAllNodesWithText("Календарь").fetchSemanticsNodes().isNotEmpty() }
        app.onNodeWithText("Календарь", useUnmergedTree = false).assertIsDisplayed()
        app.onNodeWithTag("bottom-navigation").performTouchInput { swipeLeft(width * .8f, width * .2f) }
        app.waitUntil(4_000) { app.onAllNodesWithText("Поиск вкладов").fetchSemanticsNodes().isNotEmpty() }
        app.onNodeWithText("Поиск вкладов").assertIsDisplayed()
        app.onNodeWithText("Сербия").performClick()
        app.onNodeWithContentDescription("Сравнить · Yettel Bank").performScrollTo().performClick()
        app.onNodeWithContentDescription("Сравнить · AikBank").performScrollTo().performClick()
        app.onNodeWithText("Сравнить предложения · 2/2").performScrollTo().performClick()
        app.onNodeWithText("Сравнение").assertIsDisplayed()
        app.onNodeWithText("Ставка в год").performScrollTo().assertIsDisplayed()
        app.onNodeWithContentDescription("Назад").performClick()
        app.onNodeWithText("Сравнить предложения · 2/2").performScrollTo().assertIsDisplayed()
        app.onNodeWithContentDescription("Вклады").performClick()
        app.onNodeWithText("Добавьте первый вклад").assertIsDisplayed()

        add("Первый договор", "Россия", "тинькофф", "Т-Банк", "450000.10")
        app.onNodeWithText("450\u202f000,1 ₽").assertIsDisplayed()
        app.onNodeWithContentDescription("Назад").performClick()
        add("Резерв", "Казахстан", "kaspi", "Kaspi Bank", "1200000")
        app.onNodeWithContentDescription("Назад").performClick()
        add("На переезд", "Сербия", "yettel", "Yettel Bank", "240000")
        app.onNodeWithContentDescription("Назад").performClick()
        add("Второй договор", "Россия", "альфа", "Альфа-Банк", "49.20")
        app.onNodeWithContentDescription("Назад").performClick()
        app.onNodeWithText("450\u202f049,3").performScrollTo().assertIsDisplayed()
        app.onNodeWithText("1\u202f200\u202f000").assertExists()
        app.onNodeWithText("240\u202f000").assertExists()

        app.onNodeWithText("Первый договор").performScrollTo().performClick()
        app.onNodeWithText("Отметить закрытие").performScrollTo().performClick()
        app.onNodeWithText("Перенести в архив").performClick()
        app.onNodeWithText("Архив").assertIsDisplayed()
        app.onNodeWithText("Первый договор").assertExists()
        app.onNodeWithContentDescription("Назад").performClick()
        app.onNodeWithText("49,2").performScrollTo().assertIsDisplayed()
    }

    private fun add(name: String, country: String, query: String, bank: String, amount: String) {
        if (name == "Первый договор") app.onNodeWithText("Добавить вклад").performClick()
        else app.onNodeWithText("Вклад").performClick()
        app.onNodeWithText("Выбрать банк").performClick()
        app.onNodeWithText(country).performClick()
        app.onNodeWithText("Название банка").performTextInput(query)
        app.onNodeWithText(bank).performScrollTo().performClick()
        app.onNodeWithText("Название").performScrollTo().performTextInput(name)
        app.onNodeWithText("Сумма").performScrollTo().performTextInput(amount)
        app.onNodeWithText("Ставка, % годовых").performScrollTo().performTextInput("0")
        app.onNodeWithText("Сохранить вклад").performScrollTo().performClick()
        app.onNodeWithText(name).assertIsDisplayed()
    }
}
