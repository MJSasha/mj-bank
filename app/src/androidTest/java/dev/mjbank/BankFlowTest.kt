package dev.mjbank

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class BankFlowTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    @Test fun portfolioCalendarSettingsAndArchive() {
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
        app.waitUntil(4_000) { app.onAllNodesWithText("Настройки").fetchSemanticsNodes().isNotEmpty() }
        app.onNodeWithText("Настройки").assertIsDisplayed()
        app.onNodeWithContentDescription("Поиск вкладов").assertDoesNotExist()
        app.onNodeWithText("Обновления").performClick()
        app.onNodeWithText("Проверка обновлений").performScrollTo().assertIsDisplayed()
        app.onNodeWithContentDescription("Назад").performClick()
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
        app.onNodeWithTag("maturity-carousel").performScrollTo()
            .performTouchInput { swipeLeft(width * .8f, width * .2f) }
        app.waitUntil(4_000) { app.onAllNodesWithText("2 из 4").fetchSemanticsNodes().isNotEmpty() }
        app.onNodeWithText("2 из 4").assertIsDisplayed()
        app.onNodeWithText("450\u202f049,3").performScrollTo().assertIsDisplayed()
        app.onNodeWithText("1\u202f200\u202f000").assertExists()
        app.onNodeWithText("240\u202f000").assertExists()

        app.onNode(hasText("Первый договор") and hasText("450\u202f000,1 ₽")).performScrollTo().performClick()
        app.onNodeWithText("Отметить закрытие").performScrollTo().performClick()
        app.onNodeWithText("Фактическая дата").performClick()
        app.onNodeWithText("Дата закрытия").assertIsDisplayed()
        app.onNodeWithContentDescription("Следующий месяц").assertIsNotEnabled()
        app.onNodeWithText("Готово").performClick()
        app.onNodeWithText("Перенести в архив").performClick()
        app.onNodeWithText("Архив").assertIsDisplayed()
        app.onNodeWithText("Первый договор").assertExists()
        app.onNodeWithContentDescription("Назад").performClick()
        app.onNodeWithText("49,2").performScrollTo().assertIsDisplayed()
    }

    private fun add(name: String, country: String, query: String, bank: String, amount: String, first: Boolean = false) {
        if (first) app.onNodeWithText("Добавить вклад").performClick()
        else app.onNodeWithContentDescription("Добавить вклад").performClick()
        app.onNodeWithText("Новый вклад").assertIsDisplayed()
        app.onNodeWithText("Первый договор").assertDoesNotExist()
        app.onNodeWithText("Выбрать даты").assertExists()
        app.onNodeWithText("Выбрать банк").performClick()
        app.onNodeWithText(country).performClick()
        app.onNodeWithText("Название банка").performTextInput(query)
        app.onNodeWithText(bank).performScrollTo().performClick()
        app.onNodeWithText("Название").performScrollTo().performTextInput(name)
        app.onNodeWithText("Сумма").performScrollTo().performTextInput(amount)
        app.onNodeWithText("Ставка, % годовых").performScrollTo().performTextInput(if (first) "10,5" else "0")
        val today = LocalDate.now()
        app.onNodeWithText("Период вклада").performScrollTo().performClick()
        app.onAllNodesWithText("Период вклада").filter(hasAnyAncestor(isDialog())).onFirst().assertIsDisplayed()
        app.onNodeWithContentDescription("${today.label("d MMMM yyyy")}, сегодня").performScrollTo().performClick()
        val due = if (first) today.plusMonths(1).withDayOfMonth(15) else today.plusDays(1)
        if (first) {
            app.onNodeWithContentDescription("Выбрать месяц и год").performClick()
            app.onNodeWithText("Год").performClick()
            app.onAllNodesWithText(today.year.toString()).filter(hasClickAction()).onLast().performClick()
        }
        if (java.time.YearMonth.from(due) > java.time.YearMonth.from(today)) {
            app.onNodeWithContentDescription("Следующий месяц").performClick()
        }
        app.onNodeWithContentDescription(due.label("d MMMM yyyy")).performScrollTo().performClick()
        app.onNodeWithText("Готово").performClick()
        app.onNodeWithText("Прогноз дохода").assertExists()
        app.onNodeWithText("Сохранить вклад").performClick()
        app.onNodeWithText(name).assertIsDisplayed()
    }
}
