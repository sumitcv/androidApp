package com.onelock.vault

import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlin.math.log2
import kotlin.math.min

enum class Strength(val label: String, val fraction: Float) {
    NONE("", 0f), WEAK("Weak", 0.25f), FAIR("Fair", 0.5f), GOOD("Good", 0.75f), STRONG("Strong", 1f)
}

data class Health(val weak: Boolean, val reused: Boolean, val old: Boolean) {
    val needsAttention: Boolean get() = weak || reused || old
}

object PasswordTools {
    const val OLD_AFTER_DAYS = 180
    private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val DIGITS = "0123456789"
    private const val SYMBOLS = "!@#\$%^&*()-_=+[]{};:,.?/"
    private const val AMBIGUOUS = "0O1lI"
    private val COMMON_FRAGMENTS = listOf("password", "qwerty", "123456", "letmein", "admin", "welcome", "iloveyou", "abc123", "000000")
    private val secureRandom = SecureRandom()

    fun entropyBits(password: String): Double {
        if (password.isEmpty()) return 0.0
        var pool = 0
        if (password.any { it in 'a'..'z' }) pool += 26
        if (password.any { it in 'A'..'Z' }) pool += 26
        if (password.any { it in '0'..'9' }) pool += 10
        if (password.any { !it.isLetterOrDigit() }) pool += 33
        // Repeated characters add little: cap the effective length by twice the distinct characters.
        val effectiveLength = min(password.length.toDouble(), password.toSet().size * 2.0)
        return effectiveLength * log2(pool.coerceAtLeast(2).toDouble())
    }

    fun strengthOf(password: String): Strength {
        if (password.isEmpty()) return Strength.NONE
        val lower = password.lowercase()
        if (COMMON_FRAGMENTS.any { lower.contains(it) }) return Strength.WEAK
        val bits = entropyBits(password)
        return when {
            bits < 36 -> Strength.WEAK
            bits < 50 -> Strength.FAIR
            bits < 72 -> Strength.GOOD
            else -> Strength.STRONG
        }
    }

    fun generatePassword(length: Int, upper: Boolean, lower: Boolean, digits: Boolean, symbols: Boolean, excludeAmbiguous: Boolean): String {
        val pools = buildList {
            if (upper) add(UPPER)
            if (lower) add(LOWER)
            if (digits) add(DIGITS)
            if (symbols) add(SYMBOLS)
            if (isEmpty()) add(LOWER)
        }.map { pool -> if (excludeAmbiguous) pool.filter { it !in AMBIGUOUS } else pool }
        val all = pools.joinToString("")
        val chars = CharArray(length)
        for (i in chars.indices) {
            // The first characters guarantee at least one from every selected class; the rest are drawn freely.
            chars[i] = if (i < pools.size) pools[i][secureRandom.nextInt(pools[i].length)] else all[secureRandom.nextInt(all.length)]
        }
        for (i in chars.indices.reversed()) { // Fisher-Yates shuffle
            val j = secureRandom.nextInt(i + 1)
            val tmp = chars[i]; chars[i] = chars[j]; chars[j] = tmp
        }
        return String(chars)
    }

    fun generatePIN(digits: Int): String = buildString { repeat(digits) { append(DIGITS[secureRandom.nextInt(DIGITS.length)]) } }

    /** Random, non-guessable answer such as "k7m2-x9pq-4tdw-hn6c". */
    fun generateAnswer(): String {
        val alphabet = (LOWER + DIGITS).filter { it !in AMBIGUOUS }
        return (1..4).joinToString("-") { buildString { repeat(4) { append(alphabet[secureRandom.nextInt(alphabet.length)]) } } }
    }

    fun healthOf(entries: List<Entry>, now: Long = System.currentTimeMillis()): Map<String, Health> {
        // Every main password counts: the primary one, plus the app password of "Both" entries.
        fun mainPasswords(e: Entry): List<Pair<String, Long>> =
            listOf(e.password to e.passwordChangedAt, e.appPassword to e.appPasswordChangedAt).filter { it.first.isNotEmpty() }
        val counts = entries.flatMap { e -> mainPasswords(e).map { it.first } }.groupingBy { it }.eachCount()
        val oldAfterMillis = TimeUnit.DAYS.toMillis(OLD_AFTER_DAYS.toLong())
        return entries.associate { e ->
            val pairs = mainPasswords(e)
            e.entryID to Health(
                weak = pairs.any { strengthOf(it.first) == Strength.WEAK },
                reused = pairs.any { (counts[it.first] ?: 0) > 1 },
                old = pairs.any { it.second > 0 && now - it.second > oldAfterMillis },
            )
        }
    }
}
