package com.vivianludrick.browse.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

object Format {
  const val SEP = " • "

  /** Formatters are immutable and thread-safe: build each (pattern, locale) once, not per row. */
  private val formatters = java.util.concurrent.ConcurrentHashMap<Pair<String, Locale>, DateTimeFormatter>()

  private fun pattern(pattern: String, locale: Locale): DateTimeFormatter =
    formatters.getOrPut(pattern to locale) { DateTimeFormatter.ofPattern(pattern, locale) }

  private const val SHORT_TIME = "\u0000shortTime"

  private fun shortTime(locale: Locale): DateTimeFormatter =
    formatters.getOrPut(SHORT_TIME to locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale) }

  /** 12_400_000 -> "12.4 MB". Decimal units, like Android's file sizes. */
  fun bytes(bytes: Long): String {
    if (bytes < 0) return "—"
    if (bytes < 1000) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    val exp = (ln(bytes.toDouble()) / ln(1000.0)).toInt().coerceIn(1, units.size)
    val v = bytes / 1000.0.pow(exp)
    val text = if (v >= 100) "%.0f".format(Locale.US, v) else "%.1f".format(Locale.US, v).removeSuffix(".0")
    return "$text ${units[exp - 1]}"
  }

  fun speed(bytesPerSecond: Long): String = "${bytes(bytesPerSecond)}/s"

  /** "10:42 AM" (locale aware). */
  fun time(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
    shortTime(locale).format(Instant.ofEpochMilli(epochMillis).atZone(zone))

  /** "Dec 14" */
  fun shortDate(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
    pattern("MMM d", locale).format(Instant.ofEpochMilli(epochMillis).atZone(zone))

  fun localDate(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()

  /** Section label: "Today", "Yesterday", "Monday, Dec 14" (within a week), else "Dec 14, 2025". */
  fun dayLabel(
    epochMillis: Long,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
  ): String {
    val day = localDate(epochMillis, zone)
    val today = localDate(now, zone)
    return when {
      day == today -> "Today"
      day == today.minusDays(1) -> "Yesterday"
      day.isAfter(today.minusDays(7)) -> pattern("EEEE, MMM d", locale).format(day)
      day.year == today.year -> pattern("MMM d", locale).format(day)
      else -> pattern("MMM d, yyyy", locale).format(day)
    }
  }

  /** "4 tabs", "1 bookmark". */
  fun count(n: Int, singular: String, plural: String = singular + "s"): String = "$n ${if (n == 1) singular else plural}"
}
