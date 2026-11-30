package app.shasha.core.parser

/**
 * XMLTV timestamps: `yyyyMMddHHmmss ±HHMM` (offset optional, seconds/minutes optional).
 * Parsed by hand: `java.time` needs API 26 and the app supports API 24.
 */
object XmltvTime {

    /** Epoch milliseconds, or null when the value is not a valid XMLTV time. */
    fun parse(raw: String): Long? {
        val s = raw.trim()
        var i = 0
        while (i < s.length && s[i].isDigit()) i++
        val digits = s.substring(0, i)
        if (digits.length < 8) return null
        val year = digits.substring(0, 4).toInt()
        val month = digits.substring(4, 6).toInt()
        val day = digits.substring(6, 8).toInt()
        val hour = digits.part(8) ?: 0
        val minute = digits.part(10) ?: 0
        val second = digits.part(12) ?: 0
        if (month !in 1..12 || day !in 1..31 || hour > 23 || minute > 59 || second > 60) return null

        val offsetMinutes = parseOffset(s.substring(i).trim()) ?: return null
        val days = daysFromCivil(year, month, day)
        val secs = days * 86_400L + hour * 3_600L + minute * 60L + second - offsetMinutes * 60L
        return secs * 1000L
    }

    private fun String.part(start: Int): Int? = if (length >= start + 2) substring(start, start + 2).toInt() else null

    /** "" or "Z" or "UTC"/"GMT" → 0; "+0100", "-05:30", "+01" → minutes. Null when malformed. */
    private fun parseOffset(s: String): Int? {
        if (s.isEmpty() || s.equals("Z", true) || s.equals("UTC", true) || s.equals("GMT", true)) return 0
        val sign = when (s[0]) { '+' -> 1; '-' -> -1; else -> return null }
        val d = s.substring(1).replace(":", "")
        if (d.isEmpty() || d.length > 4 || !d.all { it.isDigit() }) return null
        val h = d.take(2).toInt()
        val m = if (d.length > 2) d.substring(2).padEnd(2, '0').toInt() else 0
        return sign * (h * 60 + m)
    }

    /** Days since 1970-01-01 for a proleptic Gregorian date (Howard Hinnant's algorithm). */
    internal fun daysFromCivil(year: Int, month: Int, day: Int): Long {
        val y = (if (month <= 2) year - 1 else year).toLong()
        val era = Math.floorDiv(y, 400L)
        val yoe = y - era * 400
        val mp = (month + 9) % 12
        val doy = (153 * mp + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097 + doe - 719_468
    }

    /** Inverse of [daysFromCivil]: returns (year, month, day). */
    internal fun civilFromDays(days: Long): Triple<Int, Int, Int> {
        val z = days + 719_468
        val era = Math.floorDiv(z, 146_097L)
        val doe = z - era * 146_097
        val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
        val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
        val y = (yoe + era * 400 + if (m <= 2) 1 else 0).toInt()
        return Triple(y, m, d)
    }
}
