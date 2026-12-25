package com.onelock.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class PasswordToolsTest {
    @Test fun generatedPasswordHasLengthAndEverySelectedClass() {
        repeat(50) {
            val p = PasswordTools.generatePassword(16, upper = true, lower = true, digits = true, symbols = true, excludeAmbiguous = false)
            assertEquals(16, p.length)
            assertTrue(p.any { it.isUpperCase() })
            assertTrue(p.any { it.isLowerCase() })
            assertTrue(p.any { it.isDigit() })
            assertTrue(p.any { !it.isLetterOrDigit() })
        }
    }

    @Test fun ambiguousCharactersCanBeExcluded() {
        repeat(50) {
            val p = PasswordTools.generatePassword(40, upper = true, lower = true, digits = true, symbols = false, excludeAmbiguous = true)
            assertFalse(p.any { it in "0O1lI" })
        }
    }

    @Test fun pinHasOnlyDigits() {
        val pin = PasswordTools.generatePIN(6)
        assertEquals(6, pin.length)
        assertTrue(pin.all { it.isDigit() })
    }

    @Test fun strengthRatings() {
        assertEquals(Strength.NONE, PasswordTools.strengthOf(""))
        assertEquals(Strength.WEAK, PasswordTools.strengthOf("Password@2024!")) // common fragment
        assertEquals(Strength.WEAK, PasswordTools.strengthOf("aaaaaaaaaaaa"))
        assertEquals(Strength.STRONG, PasswordTools.strengthOf("tR7#qL9!vX2@mK5$"))
    }

    @Test fun healthFlagsWeakReusedAndOld() {
        val now = TimeUnit.DAYS.toMillis(1000)
        val longAgo = now - TimeUnit.DAYS.toMillis(PasswordTools.OLD_AFTER_DAYS + 1L)
        val strong = "tR7#qL9!vX2@mK5$"
        val health = PasswordTools.healthOf(
            listOf(
                Entry(entryID = "weak", password = "abc", passwordChangedAt = now),
                Entry(entryID = "reuse1", password = strong, passwordChangedAt = now),
                Entry(entryID = "reuse2", password = strong, passwordChangedAt = now),
                Entry(entryID = "old", password = "Zx9!Qw8@Er7#Ty6$", passwordChangedAt = longAgo),
            ),
            now,
        )
        assertEquals(Health(weak = true, reused = false, old = false), health["weak"])
        assertEquals(Health(weak = false, reused = true, old = false), health["reuse1"])
        assertEquals(Health(weak = false, reused = false, old = true), health["old"])
    }
}
