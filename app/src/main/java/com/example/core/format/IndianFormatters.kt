package com.example.core.format

import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object IndianFormatters {
    private val random = SecureRandom()
    private const val ID_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"

    /**
     * Format signed 64-bit integer paise into Indian digit grouping with explicit rupee symbol.
     * Examples: 150200 -> ₹1,502 | -849800 -> −₹8,498 | 100150 -> ₹1,001.50 | 12500000 -> ₹1,25,000
     */
    fun formatRupees(paise: Long, masked: Boolean = false): String {
        if (masked) return "₹ ••••"
        val isNegative = paise < 0
        val absPaise = if (paise == Long.MIN_VALUE) Long.MAX_VALUE else abs(paise)
        val wholeRupees = absPaise / 100L
        val remPaise = absPaise % 100L
        val grouped = formatIndianInteger(wholeRupees)
        val sign = if (isNegative) "−" else ""
        return if (remPaise == 0L) {
            "${sign}₹$grouped"
        } else {
            val remStr = remPaise.toString().padStart(2, '0')
            "${sign}₹$grouped.$remStr"
        }
    }

    fun formatIndianInteger(value: Long): String {
        val raw = value.toString()
        if (raw.length <= 3) return raw
        val lastThree = raw.takeLast(3)
        val prefix = raw.dropLast(3)
        val sb = StringBuilder()
        var count = 0
        for (i in prefix.length - 1 downTo 0) {
            sb.append(prefix[i])
            count++
            if (count % 2 == 0 && i > 0) {
                sb.append(',')
            }
        }
        return sb.reverse().toString() + "," + lastThree
    }

    /**
     * Parse user-typed rupees string (e.g. "1001", "1,001.50") to signed 64-bit paise.
     * Rejects invalid inputs, negatives when disallowed, and overflow.
     */
    fun parseRupeesToPaise(input: String, allowZero: Boolean = false): Long? {
        val cleaned = input.trim().replace(",", "").replace("₹", "").replace(" ", "")
        if (cleaned.isEmpty()) return if (allowZero) 0L else null
        if (cleaned.startsWith("-")) return null
        val parts = cleaned.split(".")
        if (parts.size > 2) return null
        val wholeStr = parts[0].ifEmpty { "0" }
        val fracStr = if (parts.size == 2) parts[1] else ""
        if (!wholeStr.all { it.isDigit() } || !fracStr.all { it.isDigit() }) return null
        if (fracStr.length > 2) return null
        val whole = wholeStr.toLongOrNull() ?: return null
        if (whole > 90_000_000_000_000L) return null // prevent overflow
        val frac = when (fracStr.length) {
            0 -> 0L
            1 -> fracStr.toLong() * 10L
            else -> fracStr.toLong()
        }
        val total = whole * 100L + frac
        if (!allowZero && total <= 0L) return null
        return total
    }

    /**
     * Format normalized integer milligrams for metal display.
     * Keeps grams / sovereigns / milligrams clear.
     */
    fun formatWeightMg(weightMg: Long, unit: String = "g"): String {
        if (weightMg <= 0L) return "0 $unit"
        return when (unit.lowercase(Locale.US)) {
            "mg" -> "$weightMg mg"
            "sovereign", "pavan", "சவரன்" -> {
                val sov = weightMg / 8000.0
                String.format(Locale.US, "%.2f %s (%.2f g)", sov, unit, weightMg / 1000.0)
            }
            else -> {
                val grams = weightMg / 1000.0
                if (weightMg % 1000L == 0L) "${weightMg / 1000L} g"
                else String.format(Locale.US, "%.2f g", grams)
            }
        }
    }

    fun parseWeightToMg(input: String, unit: String): Long? {
        val cleaned = input.trim().replace(",", "")
        val value = cleaned.toDoubleOrNull() ?: return null
        if (value <= 0.0 || value > 1_000_000.0) return null
        return when (unit.lowercase(Locale.US)) {
            "mg" -> value.toLong()
            "sovereign", "pavan", "சவரன்" -> (value * 8000.0).toLong()
            else -> (value * 1000.0).toLong()
        }
    }

    /**
     * Generate human-readable Event ID with check character: e.g. FC-7K4M-92QP
     */
    fun generateHumanEventId(): String {
        val raw = buildString {
            repeat(7) {
                append(ID_ALPHABET[random.nextInt(ID_ALPHABET.length)])
            }
        }
        val check = computeCheckChar(raw)
        val full = raw + check
        return "FC-${full.substring(0, 4)}-${full.substring(4, 8)}"
    }

    fun isValidHumanEventId(id: String): Boolean {
        val normalized = id.trim().uppercase(Locale.US)
        if (!normalized.startsWith("FC-")) return false
        val body = normalized.removePrefix("FC-").replace("-", "")
        if (body.length != 8) return false
        if (body.any { it !in ID_ALPHABET }) return false
        val payload = body.substring(0, 7)
        val expected = computeCheckChar(payload)
        return body[7] == expected
    }

    private fun computeCheckChar(payload: String): Char {
        var sum = 0
        payload.forEachIndexed { index, ch ->
            val idx = ID_ALPHABET.indexOf(ch).coerceAtLeast(0)
            sum += idx * (index + 3)
        }
        return ID_ALPHABET[sum % ID_ALPHABET.length]
    }

    fun formatTimestamp(epochMillis: Long): String {
        if (epochMillis <= 0L) return "Never"
        val fmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH)
        return fmt.format(Date(epochMillis))
    }

    fun formatDateOnly(epochMillis: Long): String {
        if (epochMillis <= 0L) return "—"
        val fmt = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
        return fmt.format(Date(epochMillis))
    }

    fun normalizeSearchText(raw: String): String {
        return raw.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
    }

    /**
     * Escape spreadsheet formula injection in CSV export (spec §6.4).
     */
    fun escapeCsvField(raw: String): String {
        val trimmedStart = raw.trimStart()
        val safe = if (
            trimmedStart.startsWith("=") ||
            trimmedStart.startsWith("+") ||
            trimmedStart.startsWith("-") ||
            trimmedStart.startsWith("@") ||
            trimmedStart.startsWith("\t") ||
            trimmedStart.startsWith("\r")
        ) {
            "'$raw"
        } else {
            raw
        }
        val escapedQuotes = safe.replace("\"", "\"\"")
        return "\"$escapedQuotes\""
    }

    fun redactPhone(phone: String?): String {
        if (phone.isNullOrBlank()) return ""
        val digits = phone.filter { it.isDigit() }
        if (digits.length < 4) return "••••"
        return "••••••" + digits.takeLast(4)
    }

    /**
     * Amount in simple words for voice confirmation (distinguish ₹101 vs ₹1,001 clearly per spec §5).
     */
    fun rupeesToReadableWords(paise: Long): String {
        val rupees = paise / 100L
        if (rupees <= 0L) return "Zero rupees"
        return when (rupees) {
            101L -> "One hundred and one rupees"
            201L -> "Two hundred and one rupees"
            501L -> "Five hundred and one rupees"
            1001L -> "One thousand and one rupees"
            2001L -> "Two thousand and one rupees"
            5001L -> "Five thousand and one rupees"
            10001L -> "Ten thousand and one rupees"
            else -> "${convertNumberToWords(rupees)} rupees"
        }
    }

    private fun convertNumberToWords(n: Long): String {
        if (n == 0L) return "Zero"
        val ones = arrayOf(
            "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
            "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
            "Seventeen", "Eighteen", "Nineteen"
        )
        val tens = arrayOf("", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety")

        fun underThousand(num: Int): String {
            val sb = StringBuilder()
            if (num >= 100) {
                sb.append(ones[num / 100]).append(" hundred")
                if (num % 100 != 0) sb.append(" and ")
            }
            val rem = num % 100
            if (rem >= 20) {
                sb.append(tens[rem / 10])
                if (rem % 10 != 0) sb.append(" ").append(ones[rem % 10])
            } else if (rem > 0) {
                sb.append(ones[rem])
            }
            return sb.toString()
        }

        val parts = mutableListOf<String>()
        var rem = n
        val crores = (rem / 10_000_000L).toInt()
        rem %= 10_000_000L
        if (crores > 0) parts.add("${underThousand(crores)} crore")

        val lakhs = (rem / 100_000L).toInt()
        rem %= 100_000L
        if (lakhs > 0) parts.add("${underThousand(lakhs)} lakh")

        val thousands = (rem / 1000L).toInt()
        rem %= 1000L
        if (thousands > 0) parts.add("${underThousand(thousands)} thousand")

        if (rem > 0) parts.add(underThousand(rem.toInt()))
        return parts.joinToString(" ").replaceFirstChar { it.uppercase(Locale.US) }
    }
}

/**
 * Parses Tamil + English gift dictation utterances such as:
 * "திருச்சி ரவி ஆயிரத்து ஒன்று" -> town="திருச்சி", name="ரவி", amountPaise=100100
 * "Madurai Selvam 501" -> town="Madurai", name="Selvam", amountPaise=50100
 */
data class ParsedGiftUtterance(
    val rawTranscript: String,
    val suggestedTown: String,
    val suggestedName: String,
    val suggestedAmountPaise: Long?,
    val uncertainFields: Set<String>
)

object BilingualGiftParser {
    private val knownTamilAmounts: Map<String, Long> = mapOf(
        "ஆயிரத்து ஒன்று" to 1001L,
        "ஆயிரத்தி ஒன்னு" to 1001L,
        "ஆயிரத்தி ஒன்று" to 1001L,
        "ரெண்டாயிரத்து ஒன்று" to 2001L,
        "இரண்டாயிரத்து ஒன்று" to 2001L,
        "ஐயாயிரத்து ஒன்று" to 5001L,
        "ஐநூற்று ஒன்று" to 501L,
        "ஐநூத்தி ஒன்னு" to 501L,
        "இருநூற்று ஒன்று" to 201L,
        "இருநூத்தி ஒன்னு" to 201L,
        "நூற்று ஒன்று" to 101L,
        "நூத்தி ஒன்னு" to 101L,
        "ஆயிரம்" to 1000L,
        "ஐநூறு" to 500L,
        "இருநூறு" to 200L,
        "நூறு" to 100L,
        "இரண்டாயிரம்" to 2000L,
        "ஐயாயிரம்" to 5000L,
        "பத்தாயிரம்" to 10000L,
        "one thousand one" to 1001L,
        "thousand one" to 1001L,
        "two thousand one" to 2001L,
        "five hundred one" to 501L,
        "two hundred one" to 201L,
        "one hundred one" to 101L
    )

    fun parse(transcript: String): ParsedGiftUtterance {
        val raw = transcript.trim()
        if (raw.isEmpty()) {
            return ParsedGiftUtterance(raw, "", "", null, setOf("town", "name", "amount"))
        }

        var working = raw
        var amountRupees: Long? = null
        val uncertain = mutableSetOf<String>()

        // 1. Check digits first
        val digitRegex = Regex("""₹?\s*(\d[\d,]{1,7})""")
        val digitMatch = digitRegex.find(working)
        if (digitMatch != null) {
            val parsed = digitMatch.groupValues[1].replace(",", "").toLongOrNull()
            if (parsed != null && parsed > 0L) {
                amountRupees = parsed
                working = working.removeRange(digitMatch.range).trim()
            }
        }

        // 2. Check Tamil / English spoken number phrases (longest first)
        if (amountRupees == null) {
            val lower = working.lowercase(Locale.ROOT)
            val matchedEntry = knownTamilAmounts.entries
                .sortedByDescending { it.key.length }
                .firstOrNull { lower.contains(it.key.lowercase(Locale.ROOT)) }
            if (matchedEntry != null) {
                amountRupees = matchedEntry.value
                val idx = lower.indexOf(matchedEntry.key.lowercase(Locale.ROOT))
                if (idx >= 0) {
                    working = (working.substring(0, idx) + " " + working.substring(idx + matchedEntry.key.length)).trim()
                }
                uncertain.add("amount") // Always highlight spoken word amount for confirmation
            }
        }

        val cleanedTokens = working
            .replace("ரூபாய்", "")
            .replace("rupees", "", ignoreCase = true)
            .replace("rs", "", ignoreCase = true)
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }

        val town: String
        val name: String
        when (cleanedTokens.size) {
            0 -> {
                town = ""
                name = ""
                uncertain.addAll(listOf("town", "name"))
            }
            1 -> {
                town = ""
                name = cleanedTokens[0]
                uncertain.add("town")
            }
            else -> {
                town = cleanedTokens.first()
                name = cleanedTokens.drop(1).joinToString(" ")
                uncertain.add("town")
            }
        }
        if (amountRupees == null) uncertain.add("amount")

        return ParsedGiftUtterance(
            rawTranscript = raw,
            suggestedTown = town,
            suggestedName = name,
            suggestedAmountPaise = amountRupees?.times(100L),
            uncertainFields = uncertain
        )
    }
}
