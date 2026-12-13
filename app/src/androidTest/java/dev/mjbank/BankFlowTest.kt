package dev.mjbank

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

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

        add("Первый договор", "Россия", "тинькофф", "Т-Банк", "450000.10", first = true)
        app.onNodeWithText("450\u202f000,1 ₽").assertIsDisplayed()
        app.onNodeWithText("По времени устройства").performScrollTo().performClick()
        app.onNodeWithText("По местному времени").performScrollTo().performClick()
        app.onNodeWithText("Время напоминания").assertIsDisplayed()
        app.onNodeWithContentDescription("10 ч.").performClick()
        app.onNodeWithContentDescription("01 мин.").performClick()
        app.onNodeWithText("Готово").performClick()
        app.onNodeWithText("10:01").assertIsDisplayed()
        app.onNodeWithContentDescription("Назад").performClick()
        app.onNodeWithContentDescription("Назад").performClick()
        add("Резерв", "Казахстан", "kaspi", "Kaspi Bank", "1200000")
        app.onNodeWithContentDescription("Назад").performClick()
        add("На переезд", "Сербия", "yettel", "Yettel Bank", "240000")
        app.onNodeWithContentDescription("Назад").performClick()
        add("Первый договор", "Россия", "тинькофф", "Т-Банк", "49.20")
        app.onNodeWithContentDescription("Назад").performClick()
        val sameName = Portfolio(app.activity.applicationContext).deposits.filter { it.name == "Первый договор" }
        assertEquals(setOf("49.20", "450000.10"), sameName.map { it.terms.amount.toPlainString() }.toSet())
        assertEquals(2, sameName.map { it.id }.distinct().size)
        app.onNodeWithText("450\u202f049,3").performScrollTo().assertIsDisplayed()
        app.onNodeWithText("1\u202f200\u202f000").assertExists()
        app.onNodeWithText("240\u202f000").assertExists()

        app.onNode(hasText("Первый договор") and hasText("450\u202f000,1 ₽")).performScrollTo().performClick()
        app.onNodeWithText("Отметить закрытие").performScrollTo().performClick()
        app.onNodeWithText("Фактическая дата").performClick()
        app.onNodeWithText("Дата закрытия").assertIsDisplayed()
        app.onNodeWithContentDescription("Следующий месяц").assertIsNotEnabled()
        app.onNodeWithText("Выбрать").performClick()
        app.onNodeWithText("Перенести в архив").performClick()
        app.onNodeWithText("Архив").assertIsDisplayed()
        app.onNodeWithText("Первый договор").assertExists()
        app.onNodeWithContentDescription("Назад").performClick()
        app.onNodeWithText("49,2").performScrollTo().assertIsDisplayed()
    }

    private fun add(name: String, country: String, query: String, bank: String, amount: String, first: Boolean = false) {
        if (first) app.onNodeWithText("Добавить вклад").performClick()
        else app.onNodeWithText("Вклад").performClick()
        app.onNodeWithText("Новый вклад").assertIsDisplayed()
        app.onNodeWithText("Первый договор").assertDoesNotExist()
        app.onAllNodesWithText("Выбрать дату").assertCountEquals(2)
        app.onNodeWithText("Выбрать банк").performClick()
        app.onNodeWithText(country).performClick()
        app.onNodeWithText("Название банка").performTextInput(query)
        app.onNodeWithText(bank).performScrollTo().performClick()
        app.onNodeWithText("Название").performScrollTo().performTextInput(name)
        app.onNodeWithText("Сумма").performScrollTo().performTextInput(amount)
        app.onNodeWithText("Ставка, % годовых").performScrollTo().performTextInput("0")
        app.onNodeWithText("Открыт").performScrollTo().performClick()
        app.onNodeWithText("Дата открытия").assertIsDisplayed()
        app.onNodeWithText("Выбрать").performClick()
        app.onNodeWithText("До").performScrollTo().performClick()
        app.onNodeWithText("Дата окончания").assertIsDisplayed()
        if (first) {
            val initial = LocalDate.now().plusDays(1)
            val date = initial.plusMonths(1).withDayOfMonth(15)
            app.onNodeWithContentDescription("Выбрать год").performClick()
            app.onAllNodesWithText(initial.year.toString()).filter(hasClickAction()).onLast().performClick()
            app.onNodeWithContentDescription("Следующий месяц").performClick()
            app.onNodeWithContentDescription(date.label("d MMMM yyyy")).performScrollTo().performClick()
            app.onNodeWithText("Выбрать").performClick()
            app.onNodeWithText(date.label("dd.MM.yyyy")).assertExists()
        } else app.onNodeWithText("Выбрать").performClick()
        app.onNodeWithText("Сохранить вклад").performScrollTo().performClick()
        app.onNodeWithText(name).assertIsDisplayed()
    }
}
