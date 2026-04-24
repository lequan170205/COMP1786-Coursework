package com.expensetracker.admin.util

import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

object CurrencyUtils {
    /**
     * Formats `amount` as a currency string using the given currency code.
     * Always uses `Locale.US` so the output matches the User App's `Intl.NumberFormat`
     * (e.g. "USD 1,234.56" rather than locale-dependent formatting).
     */
    fun format(amount: Double, currencyCode: String): String {
        return try {
            val format = NumberFormat.getCurrencyInstance(Locale.US)
            format.currency = Currency.getInstance(currencyCode.uppercase())
            format.format(amount)
        } catch (e: Exception) {
            "$amount $currencyCode"
        }
    }
}