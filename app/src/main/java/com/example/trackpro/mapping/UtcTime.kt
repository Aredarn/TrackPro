package com.example.trackpro.mapping

import java.util.Locale

// Plain calendar maths (Howard Hinnant's civil-date algorithms) so the mapping code stays pure
// Kotlin and needs no java.time on the unit-test classpath or on older Android versions.

internal fun daysFromCivil(year: Int, month: Int, day: Int): Long {
    val y = if (month <= 2) year - 1 else year
    val era = (if (y >= 0) y else y - 399) / 400
    val yoe = y - era * 400
    val doy = (153 * (month + (if (month > 2) -3 else 9)) + 2) / 5 + day - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era.toLong() * 146_097 + doe - 719_468
}

internal fun civilFromDays(days: Long): Triple<Int, Int, Int> {
    val z = days + 719_468
    val era = (if (z >= 0) z else z - 146_096) / 146_097
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
    val m = (mp + (if (mp < 10) 3 else -9)).toInt()
    val y = (yoe + era * 400).toInt() + (if (m <= 2) 1 else 0)
    return Triple(y, m, d)
}

/** `2026-12-02T15:28:46.040Z` — fixed format, never locale-dependent. */
internal fun isoUtc(millis: Long): String {
    val days = Math.floorDiv(millis, 86_400_000L)
    val inDay = Math.floorMod(millis, 86_400_000L)
    val (y, mo, d) = civilFromDays(days)
    val h = (inDay / 3_600_000).toInt()
    val mi = (inDay / 60_000 % 60).toInt()
    val s = (inDay / 1_000 % 60).toInt()
    val ms = (inDay % 1_000).toInt()
    return String.format(Locale.ROOT, "%04d-%02d-%02dT%02d:%02d:%02d.%03dZ", y, mo, d, h, mi, s, ms)
}
