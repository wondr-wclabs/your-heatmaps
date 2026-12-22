package com.example.yourheatmaps.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DwellDotAppearanceTest {
  @Test fun `duration bands match the legend at every boundary`() {
    val cases = listOf(
      0L to 0, 899_999L to 0, 900_000L to 1, 3_599_999L to 1,
      3_600_000L to 2, 7_199_999L to 2, 7_200_000L to 3,
      14_399_999L to 3, 14_400_000L to 4,
    )
    cases.forEach { (duration, band) ->
      assertEquals(DwellSpectrum[band], dwellDotAppearance(duration, 100f).colorHex)
    }
  }

  @Test fun `longer recorded time increases dot size`() {
    val short = dwellDotAppearance(60_000L, 100f)
    val long = dwellDotAppearance(7_200_000L, 100f)
    assertTrue(long.radius > short.radius)
    assertEquals(14f, dwellDotAppearance(Long.MAX_VALUE, 100f).radius, 0.001f)
  }

  @Test fun `adjacent dots leave space at street zoom`() {
    val dot = dwellDotAppearance(14_400_000L, 10f)
    assertEquals(4.2f, dot.radius, .001f)
    assertTrue(dot.radius * 2 < 10f)
  }

  @Test fun `zero and negative input stays bounded`() {
    val dot = dwellDotAppearance(-1L, 0f)
    assertEquals(DwellSpectrum.first(), dot.colorHex)
    assertEquals(1.5f, dot.radius, .001f)
  }
}
