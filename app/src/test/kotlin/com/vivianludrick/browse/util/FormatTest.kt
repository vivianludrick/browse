package com.vivianludrick.browse.util

import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
  private val zone = ZoneOffset.UTC
  private fun at(y: Int, m: Int, d: Int, h: Int = 12) = LocalDateTime.of(y, m, d, h, 0).toInstant(zone).toEpochMilli()
  private val now = at(2026, 12, 16)

  @Test fun bytes() {
    assertEquals("512 B", Format.bytes(512))
    assertEquals("12.4 MB", Format.bytes(12_400_000))
    assertEquals("142 MB", Format.bytes(142_000_000))
    assertEquals("1.1 GB", Format.bytes(1_100_000_000))
    assertEquals("3 MB", Format.bytes(3_000_000))
  }

  @Test fun dayLabels() {
    assertEquals("Today", Format.dayLabel(at(2026, 12, 16, 1), now, zone, Locale.US))
    assertEquals("Yesterday", Format.dayLabel(at(2026, 12, 15), now, zone, Locale.US))
    assertEquals("Monday, Dec 14", Format.dayLabel(at(2026, 12, 14), now, zone, Locale.US))
    assertEquals("Nov 2", Format.dayLabel(at(2026, 11, 2), now, zone, Locale.US))
    assertEquals("Dec 14, 2025", Format.dayLabel(at(2025, 12, 14), now, zone, Locale.US))
  }

  @Test fun count() {
    assertEquals("1 tab", Format.count(1, "tab"))
    assertEquals("4 tabs", Format.count(4, "tab"))
  }
}
