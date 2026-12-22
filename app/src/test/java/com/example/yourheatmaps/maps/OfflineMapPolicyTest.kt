package com.example.yourheatmaps.maps

import org.junit.Assert.*
import org.junit.Test

class OfflineMapPolicyTest {
  @Test fun lowerBoundResourceCountMustNeverPrematurelyMarkReady() {
    assertFalse(offlineResourcesComplete(20, 20, false))
    assertFalse(offlineResourcesComplete(0, 0, true))
    assertFalse(offlineResourcesComplete(19, 20, true))
    assertTrue(offlineResourcesComplete(20, 20, true))
  }
  private val pack = OfflineMapPack(1, "Home", offlineBounds(6.5, 3.3, 5), "file:///local.json", complete = true)
  @Test fun boundsContainCenterAndCoverChosenRadius() {
    val bounds = offlineBounds(6.5, 3.3, 5)
    assertTrue(bounds.contains(6.5, 3.3))
    assertTrue(bounds.contains(bounds.south, bounds.west))
    assertEquals(10_000.0, (bounds.north - bounds.south) * 111_195, .001)
    assertFalse(bounds.contains(Double.NaN, 3.3))
    assertFalse(bounds.contains(7.0, 3.3))
  }
  @Test fun rejectsUnsupportedAndUnboundedAreas() {
    listOf(Triple(Double.NaN, 3.0, 5), Triple(90.0, 3.0, 5), Triple(0.0, 180.0, 1),
      Triple(0.0, -180.0, 1), Triple(0.0, 3.0, 0), Triple(0.0, 3.0, 11)).forEach {
      assertThrows(IllegalArgumentException::class.java) { offlineBounds(it.first, it.second, it.third) }
    }
  }
  @Test fun onlineUsesAtlasButOfflineUsesOnlyCompleteCoveringPack() {
    val online = OfflineMapsState(packs = listOf(pack), networkAvailable = true)
    assertEquals(ONLINE_ATLAS_STYLE, online.styleFor(6.5, 3.3, 14.0))
    assertEquals(pack.styleUri, online.copy(offlineOnly = true).styleFor(6.5, 3.3, 14.0))
    assertEquals(pack.styleUri, online.copy(networkAvailable = false).styleFor(6.5, 3.3, 14.0))
    assertEquals(OFFLINE_OVERVIEW_STYLE, online.copy(offlineOnly = true).styleFor(7.5, 3.3, 14.0))
    assertEquals(pack.styleUri, online.copy(offlineOnly = true).styleFor(6.5, 3.3, 20.0))
    assertEquals(OFFLINE_OVERVIEW_STYLE, online.copy(networkAvailable = false,
      packs = listOf(pack.copy(complete = false, downloading = true))).styleFor(6.5, 3.3, 14.0))
  }
  @Test fun progressNeverInventsPercentFromAnUnknownTotal() {
    assertNull(pack.copy(completedResources = 10, requiredResources = 20).progress)
    assertNull(pack.copy(preciseCount = true, requiredResources = 0).progress)
    assertEquals(.5, pack.copy(completedResources = 10, requiredResources = 20, preciseCount = true).progress!!, 0.0)
    assertEquals(1.0, pack.copy(completedResources = 30, requiredResources = 20, preciseCount = true).progress!!, 0.0)
  }
  @Test fun offlineCoverageRejectsInvalidZoomAndCoordinates() {
    assertFalse(pack.covers(6.5, 3.3, Double.NaN))
    assertFalse(pack.covers(6.5, 3.3, -1.0))
    assertTrue(pack.covers(6.5, 3.3, 16.0))
    assertTrue(pack.covers(6.5, 3.3, 22.0))
    assertFalse(pack.covers(6.5, 3.3, 26.0))
    assertFalse(pack.covers(Double.POSITIVE_INFINITY, 3.3, 14.0))
  }
}
