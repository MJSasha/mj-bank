package dev.mjbank

import android.animation.ValueAnimator
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class BankFlowTest {
    private fun text(id: Int, vararg args: Any) = if (args.isEmpty()) app.activity.getString(id) else app.activity.getString(id, *args)
    private fun amount(value: String) = BigDecimal(value).formatted()

    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    @Test fun portfolioNavigationAndArchive() {
        val device = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            device.executeShellCommand("pm grant dev.mjbank android.permission.POST_NOTIFICATIONS").close()
        }
        app.waitUntil(8_000) { app.onAllNodesWithText(text(R.string.my_deposits)).fetchSemanticsNodes().isNotEmpty() }
        app.waitUntil(8_000) { app.onAllNodesWithTag("startup-banner").fetchSemanticsNodes().isEmpty() }
        app.onNodeWithText(text(R.string.first_deposit)).assertIsDisplayed()

        val portfolioHeading = app.onNodeWithText(text(R.string.my_deposits))
        val headingAtRest = portfolioHeading.getUnclippedBoundsInRoot().left
        val animationsEnabled = app.runOnIdle { ValueAnimator.areAnimatorsEnabled() }
        app.onRoot().performTouchInput {
            down(center)
            moveTo(center.copy(x = center.x - width * .10f), delayMillis = 160)
        }
        val headingDuringDrag = portfolioHeading.getUnclippedBoundsInRoot().left
        if (animationsEnabled) {
            assertTrue("The portfolio should follow the pointer before release", headingDuringDrag < headingAtRest)
        } else {
            assertEquals("The portfolio should stay still when animations are disabled", headingAtRest, headingDuringDrag)
        }
        app.onRoot().performTouchInput {
            advanceEventTime(160)
            up()
        }
        assertEquals(
            "A short drag should return the portfolio to its original position",
            headingAtRest,
            portfolioHeading.getUnclippedBoundsInRoot().left,
        )

        app.onNodeWithTag("bottom-navigation").performTouchInput { swipeLeft(width * .8f, width * .2f) }
        app.waitUntil(4_000) { app.onAllNodesWithText(text(R.string.review_debits)).fetchSemanticsNodes().isNotEmpty() }
        app.onNodeWithText(text(R.string.review_debits)).assertIsDisplayed()
        app.onRoot().performTouchInput {
            swipe(start = center.copy(x = width * .8f), end = center.copy(x = width * .2f))
        }
        app.waitUntil(4_000) { app.onAllNodesWithText(text(R.string.settings)).fetchSemanticsNodes().isNotEmpty() }
        app.onNodeWithText(text(R.string.settings)).assertIsDisplayed()
        app.onNodeWithContentDescription("Поиск вкладов").assertDoesNotExist()
        app.onNodeWithText(text(R.string.updates)).performScrollTo().performClick()
        assertUpdatesPage()
        val preferences = app.activity.getSharedPreferences("updates", android.content.Context.MODE_PRIVATE)
        val automaticBefore = preferences.getBoolean("automatic", true)
        val automatic = app.onNodeWithText(text(dev.mjbase.ui.R.string.mj_update_automatic))
        automatic.performScrollTo().performClick()
        app.runOnIdle { assertEquals(!automaticBefore, preferences.getBoolean("automatic", true)) }
        automatic.performClick()
        app.runOnIdle { assertEquals(automaticBefore, preferences.getBoolean("automatic", true)) }
        app.onNodeWithContentDescription(text(R.string.back)).performClick()
        app.onNodeWithText(text(R.string.storage_and_cache)).performScrollTo().performClick()
        val noHistoryLimit = app.onNodeWithText(text(R.string.freedom_history_unlimited))
        val ninetyDays = app.onNodeWithText(text(R.string.freedom_history_days, 90))
        noHistoryLimit.assertIsSelected()
        ninetyDays.performClick().assertIsSelected()
        app.onNodeWithContentDescription(text(R.string.back)).performClick()
        app.onNodeWithText(text(R.string.storage_and_cache)).performScrollTo().performClick()
        ninetyDays.assertIsSelected()
        noHistoryLimit.performClick().assertIsSelected()
        app.onNodeWithContentDescription(text(R.string.back)).performClick()
        app.onNodeWithContentDescription(text(R.string.deposits)).performClick()
        app.onNodeWithText(text(R.string.first_deposit)).assertIsDisplayed()

        add("Первый договор", text(R.string.country_ru), "тинькофф", "Т-Банк", "450000.10", first = true)
        app.onNodeWithText(amount("450000.10") + " ₽").assertIsDisplayed()
        app.onNodeWithText(text(R.string.device_time)).performScrollTo().performClick()
        app.onNodeWithText(text(R.string.reminder_day_after_closure)).performScrollTo()
            .assertIsNotSelected().performClick().assertIsSelected()
        app.onNodeWithText(text(R.string.local_time)).performScrollTo().performClick()
        app.onNodeWithText(text(R.string.reminder_time)).assertIsDisplayed()
        app.onNodeWithContentDescription("10 ${text(R.string.hours_short)}").performClick()
        app.onNodeWithContentDescription("01 ${text(R.string.minutes_short)}").performClick()
        app.onNodeWithText(text(R.string.done)).performClick()
        app.onNodeWithText("10:01").assertIsDisplayed()
        app.onNodeWithContentDescription(text(R.string.back)).performClick()
        app.onNodeWithContentDescription(text(R.string.back)).performClick()
        val carouselIndicator = app.onNodeWithTag("maturity-carousel-indicator")
        carouselIndicator.assertDoesNotExist()
        add("Резерв", text(R.string.country_kz), "kaspi", "Kaspi Bank", "1200000")
        app.onNodeWithContentDescription(text(R.string.back)).performClick()
        add("На переезд", text(R.string.country_rs), "yettel", "Yettel Bank", "240000")
        app.onNodeWithContentDescription(text(R.string.back)).performClick()
        add("Первый договор", text(R.string.country_ru), "тинькофф", "Т-Банк", "49.20")
        app.onNodeWithContentDescription(text(R.string.back)).performClick()
        val sameName = Portfolio(app.activity.applicationContext).deposits.filter { it.name == "Первый договор" }
        assertEquals(setOf("49.20", "450000.10"), sameName.map { it.terms.amount.toPlainString() }.toSet())
        assertEquals(2, sameName.map { it.id }.distinct().size)
        carouselIndicator.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.carousel_position, 1, 3)))
        app.onNodeWithTag("maturity-carousel").performScrollTo()
            .performTouchInput { swipeLeft(width * .8f, width * .2f) }
        carouselIndicator.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.carousel_position, 2, 3)))
        app.onNodeWithText(text(R.string.carousel_position, 2, 3)).assertDoesNotExist()
        val thirdPage = text(R.string.carousel_position, 3, 3)
        app.onNodeWithContentDescription(thirdPage).performScrollTo().performClick().assertIsSelected()
        carouselIndicator.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, thirdPage))
        val middleDot = app.onNodeWithContentDescription(text(R.string.carousel_position, 2, 3))
        middleDot.performTouchInput { click(center) }.assertIsSelected()
        app.onNodeWithContentDescription(thirdPage).performClick().assertIsSelected()
        val addButton = app.onNodeWithContentDescription(text(R.string.add_deposit))
        val addButtonTop = addButton.getUnclippedBoundsInRoot().top
        val thirdDeposit = activeDeposits(Portfolio(app.activity.applicationContext).deposits)[2]
        app.onNode(hasText(thirdDeposit.terms.money) and hasAnyAncestor(hasTestTag("maturity-carousel")))
            .performScrollTo().performClick()
        app.onNodeWithText(thirdDeposit.name).assertIsDisplayed()
        app.onNodeWithText(text(R.string.device_time)).performScrollTo().performClick()
        val reminders = app.onNodeWithText(text(R.string.notify))
        reminders.assertIsOn().performClick().assertIsOff()
        app.onNodeWithText(text(R.string.reminders_off)).assertExists()
        app.onNodeWithContentDescription(text(R.string.back)).performClick()
        app.onNodeWithText(text(R.string.reminders_off)).assertExists()
        app.mainClock.autoAdvance = false
        try {
            app.onNodeWithContentDescription(text(R.string.back)).performClick()
            repeat(16) {
                app.mainClock.advanceTimeByFrame()
                if (app.onAllNodesWithContentDescription(text(R.string.add_deposit)).fetchSemanticsNodes().isNotEmpty()) {
                    assertEquals("The portfolio header should stay still during the return", addButtonTop,
                        addButton.getUnclippedBoundsInRoot().top)
                }
            }
        } finally {
            app.mainClock.autoAdvance = true
        }
        assertEquals(addButtonTop, addButton.getUnclippedBoundsInRoot().top)
        carouselIndicator.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, thirdPage))

        app.onNodeWithText(amount("450049.30")).performScrollTo().assertIsDisplayed()
        app.onNodeWithText(amount("1200000")).assertExists()
        app.onNodeWithText(amount("240000")).assertExists()

        app.onNode(hasText("Первый договор") and hasText(amount("450000.10") + " ₽")).performScrollTo().performClick()
        app.onNodeWithText(text(R.string.mark_closed)).performScrollTo().performClick()
        app.onNodeWithText(text(R.string.actual_date)).performSemanticsAction(SemanticsActions.OnClick)
        app.waitUntil(4_000) { app.onAllNodesWithText(text(R.string.closing_date)).fetchSemanticsNodes().isNotEmpty() }
        app.onNodeWithText(text(R.string.closing_date)).assertIsDisplayed()
        app.onNodeWithContentDescription(text(R.string.next_month)).assertIsNotEnabled()
        app.onNodeWithText(text(R.string.done)).performClick()
        app.onNodeWithText(text(R.string.move_to_archive)).performClick()
        app.onNodeWithText(text(R.string.archive)).assertIsDisplayed()
        app.onNodeWithText("Первый договор").assertExists()
        app.onNodeWithContentDescription(text(R.string.back)).performClick()
        app.onNodeWithText(amount("49.20")).performScrollTo().assertIsDisplayed()
    }

    @Test fun zenmoneySyncAndSettingsHaveSeparateDestinations() {
        app.waitUntil(8_000) { app.onAllNodesWithTag("startup-banner").fetchSemanticsNodes().isEmpty() }
        val syncTab = app.onNodeWithContentDescription(text(R.string.zenmoney))
        val openSettings = app.onNodeWithText(text(R.string.connection_settings))
        val toggle = app.onNodeWithText(text(R.string.zenmoney_enable_sync))
        val token = app.onNodeWithText(text(R.string.zen_token))
        val loadPdf = app.onNodeWithText(text(R.string.load_pdf))
        val back = app.onNodeWithContentDescription(text(R.string.back))

        syncTab.performClick()
        app.onNodeWithText(text(R.string.zenmoney_sync_disabled)).assertIsDisplayed()
        loadPdf.assertDoesNotExist()
        openSettings.performClick()
        toggle.assertIsOff().performClick().assertIsOn()
        token.assertIsDisplayed()
        app.onNodeWithText(text(R.string.freedom_notifications)).performScrollTo().assertIsDisplayed()
        loadPdf.assertDoesNotExist()
        back.performClick()

        loadPdf.assertIsDisplayed()
        token.assertDoesNotExist()
        app.onNodeWithText(text(R.string.all_dates)).performScrollTo().performClick()
        app.onNodeWithText(text(R.string.last_month)).performClick()
        val previousMonth = java.time.YearMonth.now().minusMonths(1)
        val period = "${previousMonth.atDay(1).label("dd.MM.yyyy")} — ${previousMonth.atEndOfMonth().label("dd.MM.yyyy")}"
        app.onNodeWithText(period).assertIsDisplayed()
        app.onNodeWithContentDescription(text(R.string.deposits)).performClick()
        syncTab.performClick()
        app.onNodeWithText(period).performScrollTo().assertIsDisplayed()

        app.onNodeWithContentDescription(text(R.string.settings)).performClick()
        app.onNodeWithText(text(R.string.zenmoney)).performScrollTo().performClick()
        toggle.assertIsOn().performClick().assertIsOff()
        back.performClick()
        app.onNodeWithText(text(R.string.settings)).assertExists()
        syncTab.performClick()
        app.onNodeWithText(text(R.string.zenmoney_sync_disabled)).assertIsDisplayed()
    }

    @Test fun preferenceCardsOpenAppearanceAndUpdates() {
        app.waitUntil(8_000) { app.onAllNodesWithTag("startup-banner").fetchSemanticsNodes().isEmpty() }
        app.onNodeWithContentDescription(text(R.string.settings)).performClick()
        app.onNodeWithText(text(R.string.settings_app)).assertIsDisplayed()
        app.onNodeWithText(text(R.string.settings_integrations)).performScrollTo().assertIsDisplayed()

        app.onNodeWithText(text(R.string.theme)).performScrollTo().performClick()
        app.onNodeWithText(text(R.string.settings_color_scheme)).assertIsDisplayed()
        app.onNodeWithText(text(R.string.theme_light)).performScrollTo().performClick().assertIsSelected()
        app.onNodeWithText(text(R.string.theme_system)).performScrollTo().performClick().assertIsSelected()
        app.onNodeWithContentDescription(text(R.string.back)).performClick()

        app.onNodeWithText(text(R.string.updates)).performScrollTo().performClick()
        assertUpdatesPage()
    }

    private fun assertUpdatesPage() {
        app.onNode(
            hasText(text(dev.mjbase.ui.R.string.mj_update_installed)) or
                hasText(text(dev.mjbase.ui.R.string.mj_update_available)),
        ).assertIsDisplayed()
    }

    private fun add(name: String, country: String, query: String, bank: String, amount: String, first: Boolean = false) {
        if (first) app.onNodeWithText(text(R.string.add_deposit)).performScrollTo().performClick()
        else app.onNodeWithContentDescription(text(R.string.add_deposit)).performClick()
        app.onNodeWithText(text(R.string.new_deposit)).assertIsDisplayed()
        app.onNodeWithText("Первый договор").assertDoesNotExist()
        app.onNodeWithText(text(R.string.choose_dates)).assertExists()
        app.onNodeWithText(text(R.string.choose_bank)).performClick()
        app.onNodeWithText(country).performClick()
        app.onNodeWithText(text(R.string.bank_name)).performTextInput(query)
        app.onNodeWithText(bank).performScrollTo().performClick()
        if (first) {
            app.onNodeWithText(text(R.string.currency)).performClick()
            app.onNodeWithText("USD").performClick()
            app.onNodeWithText(text(R.string.cancel)).performClick()
            app.onNodeWithText("RUB").assertExists()
            app.onNodeWithText("USD").assertDoesNotExist()
            app.onNodeWithText(text(R.string.currency)).performClick()
            app.onNodeWithText("EUR").performClick()
            app.onNodeWithText(text(R.string.done)).performClick()
            app.onNodeWithText("EUR").assertExists()
            app.onNodeWithText(text(R.string.currency)).performClick()
            app.onNodeWithText("RUB").performClick()
            app.onNodeWithText(text(R.string.done)).performClick()
        }
        app.onNodeWithText(text(R.string.name)).performScrollTo().performTextInput(name)
        app.onNodeWithText(text(R.string.amount)).performScrollTo().performTextInput(amount)
        app.onNodeWithText(text(R.string.annual_rate_field)).performScrollTo().performTextInput(if (first) "10,5" else "0")
        val today = LocalDate.now()
        app.onNodeWithText(text(R.string.deposit_period)).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        val periodDialog = app.onAllNodesWithText(text(R.string.deposit_period)).filter(hasAnyAncestor(isDialog()))
        app.waitUntil(4_000) { periodDialog.fetchSemanticsNodes().isNotEmpty() }
        periodDialog.onFirst().assertIsDisplayed()
        app.onNodeWithContentDescription("${today.label("d MMMM yyyy")}${text(R.string.today_suffix)}").performScrollTo().performClick()
        val due = if (first) today.plusMonths(1).withDayOfMonth(15) else today.plusDays(1)
        if (first) {
            app.onNodeWithContentDescription(text(R.string.choose_month_year)).performClick()
            app.onNodeWithText(text(R.string.year)).performClick()
            app.onAllNodesWithText(today.year.toString()).filter(hasClickAction()).onLast().performClick()
        }
        if (java.time.YearMonth.from(due) > java.time.YearMonth.from(today)) {
            app.onNodeWithContentDescription(text(R.string.next_month)).performClick()
        }
        app.onNodeWithContentDescription(due.label("d MMMM yyyy")).performScrollTo().performClick()
        app.onNodeWithText(text(R.string.done)).performClick()
        app.onNodeWithText(text(R.string.interest_forecast)).assertExists()
        app.onNodeWithText(text(R.string.save_deposit)).performClick()
        val savedHeading = hasText(name) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        app.waitUntil(8_000) { app.onAllNodes(savedHeading).fetchSemanticsNodes().isNotEmpty() }
        app.onNode(savedHeading).performScrollTo().assertIsDisplayed()
    }
}
