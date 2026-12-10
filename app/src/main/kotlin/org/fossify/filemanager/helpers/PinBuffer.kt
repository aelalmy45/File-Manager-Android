package org.fossify.filemanager.helpers

import java.util.Locale

/**
 * The PIN the vault screen collects. Kept apart from the screen so the exact sequence of taps can
 * be tested: the buffer always stores Latin digits, whatever the keypad shows, so a PIN set with
 * Arabic-Indic numerals and the same PIN typed later open the same vault.
 */
class PinBuffer(private val length: Int = 4) {
    private val digits = StringBuilder()

    val size: Int get() = digits.length

    fun isEmpty(): Boolean = digits.isEmpty()

    /** Adds one key. Returns true when the buffer now holds a complete PIN. */
    fun append(key: String): Boolean {
        if (digits.length >= length) {
            return false
        }

        val normalized = normalize(key)
        if (normalized.isEmpty()) {
            return false
        }

        for (char in normalized) {
            if (digits.length >= length) {
                break
            }
            digits.append(char)
        }
        return digits.length == length
    }

    fun backspace() {
        if (digits.isNotEmpty()) {
            digits.deleteCharAt(digits.length - 1)
        }
    }

    fun clear() {
        digits.setLength(0)
    }

    fun value(): String = digits.toString()

    companion object {
        private const val ARABIC_INDIC = "٠١٢٣٤٥٦٧٨٩"
        private const val EXTENDED_ARABIC_INDIC = "۰۱۲۳۴۵۶۷۸۹"
        private const val LATIN = "0123456789"

        /** Turns Arabic-Indic or Persian digits into Latin ones; anything else is dropped. */
        fun normalize(input: String): String {
            val out = StringBuilder()
            for (char in input) {
                val arabic = ARABIC_INDIC.indexOf(char)
                val extended = EXTENDED_ARABIC_INDIC.indexOf(char)
                when {
                    arabic >= 0 -> out.append(LATIN[arabic])
                    extended >= 0 -> out.append(LATIN[extended])
                    LATIN.indexOf(char) >= 0 -> out.append(char)
                }
            }
            return out.toString()
        }

        /** The digits as this phone's language writes them, for the keypad labels. */
        fun localize(digits: String, arabic: Boolean): String {
            if (!arabic) {
                return digits
            }

            val out = StringBuilder()
            for (char in digits) {
                val index = LATIN.indexOf(char)
                out.append(if (index >= 0) ARABIC_INDIC[index] else char)
            }
            return out.toString()
        }

        fun isArabic(): Boolean = Locale.getDefault().language == "ar"
    }
}
