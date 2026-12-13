package dev.mjbank

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.temporal.ChronoUnit

internal fun Terms.estimatedInterest(): BigDecimal {
    if (due <= opened || rate.signum() <= 0) return BigDecimal.ZERO.setScale(2)
    val precision = MathContext.DECIMAL128
    val dailyRate = rate.movePointLeft(2).divide(BigDecimal.valueOf(365), precision)
    fun interest(balance: BigDecimal, days: Long) = balance.multiply(dailyRate, precision)
        .multiply(BigDecimal.valueOf(days), precision)
    if (payout != "С капитализацией") {
        return interest(amount, ChronoUnit.DAYS.between(opened, due)).setScale(2, RoundingMode.HALF_UP)
    }
    var balance = amount
    var from = opened
    var month = 1L
    while (from < due) {
        val to = minOf(opened.plusMonths(month++), due)
        balance = balance.add(interest(balance, ChronoUnit.DAYS.between(from, to)), precision)
        from = to
    }
    return balance.subtract(amount).setScale(2, RoundingMode.HALF_UP)
}

@Composable
internal fun InterestForecast(terms: Terms) {
    val interest = remember(terms) { terms.estimatedInterest() }
    SettingsGroup {
        InfoRow("Прогноз дохода", "${interest.formatted()} ${currencies.getValue(terms.currency)}")
    }
    val accrual = when (terms.payout) {
        "С капитализацией" -> "Ежемесячная капитализация"
        else -> "Без капитализации"
    }
    Hint("$accrual · база 365 дней · до налогов")
}
