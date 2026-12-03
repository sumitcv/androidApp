package com.local.nammametropulse.util

import com.local.nammametropulse.domain.MetroLine

/** Namma Metro Purple (#6A1B9A) and Green (#2E7D32), as ARGB ints (used by both Compose and the notification). */
fun lineColorArgb(line: MetroLine): Int = when (line) {
    MetroLine.PURPLE -> 0xFF6A1B9A.toInt()
    MetroLine.GREEN -> 0xFF2E7D32.toInt()
}
