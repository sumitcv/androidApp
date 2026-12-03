package com.local.nammametropulse.domain

import java.util.Locale

/** A Namma Metro smart card or NCMC the commuter keeps track of. Money is in paise to avoid rounding errors. */
data class MetroCard(
    val id: Long,
    val nickname: String,
    val cardNumber: String,
    /** Absolute path of the card photo inside the app's private storage, or null. */
    val imagePath: String?,
    val balancePaise: Long,
    val updatedAtMillis: Long,
)

enum class TransactionKind(val label: String) {
    TRIP_FARE("Trip fare (estimate)"),
    TOP_UP("Top-up"),
    MANUAL_EDIT("Balance edited"),
}

data class CardTransaction(
    val id: Long,
    val cardId: Long,
    /** Positive adds money, negative takes it off. */
    val amountPaise: Long,
    val kind: TransactionKind,
    val note: String,
    val timestampMillis: Long,
    val balanceAfterPaise: Long,
)

object CardRules {
    const val MAX_CARDS = 4
    const val MIN_DIGITS = 10
    const val MAX_DIGITS = 12
    const val MAX_NICKNAME = 24
    const val MAX_BALANCE_PAISE = 100_000_00L // Rs 1,00,000

    /** Keeps digits only, so a number pasted with spaces or dashes still works. */
    fun digitsOnly(text: String): String = text.filter { it.isDigit() }

    /** Returns a message for the commuter, or null when the number is acceptable. */
    fun validateNumber(text: String): String? {
        val digits = digitsOnly(text)
        return when {
            digits.length < MIN_DIGITS || digits.length > MAX_DIGITS -> "Card number must have $MIN_DIGITS to $MAX_DIGITS digits."
            else -> null
        }
    }

    fun validateNickname(text: String): String? = when {
        text.isBlank() -> "Give the card a nickname."
        text.trim().length > MAX_NICKNAME -> "Nickname can have at most $MAX_NICKNAME characters."
        else -> null
    }

    /** "1234 5678 90" style grouping for display. */
    fun grouped(number: String): String = digitsOnly(number).chunked(4).joinToString(" ")

    /** Last four digits for a masked display. */
    fun masked(number: String): String {
        val digits = digitsOnly(number)
        return if (digits.length <= 4) digits else "•••• " + digits.takeLast(4)
    }

    fun formatRupees(paise: Long): String {
        val sign = if (paise < 0) "-" else ""
        val absolute = kotlin.math.abs(paise)
        return String.format(Locale.US, "%s₹%d.%02d", sign, absolute / 100, absolute % 100)
    }

    /** "120", "120.5" or "120.50" to paise; null for anything else, a negative amount, or a very large one. */
    fun parseRupees(text: String): Long? {
        val trimmed = text.trim().removePrefix("₹").trim()
        if (!Regex("""\d{1,6}(\.\d{1,2})?""").matches(trimmed)) return null
        val parts = trimmed.split('.')
        val rupees = parts[0].toLong()
        val paise = parts.getOrNull(1)?.padEnd(2, '0')?.toLong() ?: 0L
        val total = rupees * 100 + paise
        return total.takeIf { it <= MAX_BALANCE_PAISE }
    }
}
