package com.example.yourheatmaps.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.yourheatmaps.data.*
import com.example.yourheatmaps.data.db.LocationSampleEntity
import com.example.yourheatmaps.data.db.NamedPlaceEntity
import com.example.yourheatmaps.theme.YourHeatmapsTheme
import com.example.yourheatmaps.maps.OFFLINE_OVERVIEW_STYLE
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory.visibility

/** Fixture geography exists ONLY in an isolated test MapView, never in Room/provider data. */
@RunWith(AndroidJUnit4::class)
class MapRenderingTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun snapshot(controller: HeatmarkMapController): Bitmap {
    val result = AtomicReference<Bitmap>()
    compose.runOnIdle { controller.map!!.snapshot { result.set(it) } }
    compose.waitUntil(10_000) { result.get() != null }
    return result.get()
  }

  /** Count isolated colored glyphs in actual native-rendered pixels, not source features. */
  private fun components(bitmap: Bitmap, colors: List<String>): Int {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    val palette = colors.map(Color::parseColor)
    val mask = BooleanArray(pixels.size) { i -> palette.any { color ->
      kotlin.math.abs(Color.red(pixels[i]) - Color.red(color)) < 35 &&
        kotlin.math.abs(Color.green(pixels[i]) - Color.green(color)) < 35 &&
        kotlin.math.abs(Color.blue(pixels[i]) - Color.blue(color)) < 35
    } }
    val queue = IntArray(pixels.size)
    var count = 0
    for (start in mask.indices) {
      if (!mask[start]) continue
      var head = 0; var tail = 1
      queue[0] = start; mask[start] = false
      while (head < tail) {
        val index = queue[head++]
        val x = index % bitmap.width
        val neighbors = intArrayOf(if (x > 0) index - 1 else -1,
          if (x + 1 < bitmap.width) index + 1 else -1, index - bitmap.width, index + bitmap.width)
        for (neighbor in neighbors) if (neighbor in mask.indices && mask[neighbor]) {
          mask[neighbor] = false; queue[tail++] = neighbor
        }
      }
      if (tail >= 3) count++
    }
    return count
  }

  private fun awaitGlyphs(controller: HeatmarkMapController, colors: List<String>, expected: Int, name: String) {
    // GeoJSON/camera updates are applied on the native render thread, not Compose's idle queue.
    var count = -1
    var last: Bitmap? = null
    val deadline = android.os.SystemClock.elapsedRealtime() + 15_000
    while (android.os.SystemClock.elapsedRealtime() < deadline) {
      last?.recycle()
      last = snapshot(controller)
      count = components(last, colors)
      if (count == expected) { last.recycle(); return }
      android.os.SystemClock.sleep(100)
    }
    last?.let { bitmap -> java.io.File(compose.activity.cacheDir, "map-rendering-test.png").outputStream().use {
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
    } }
    assertEquals(name, expected, count)
  }

  private fun awaitAppearance(controller: HeatmarkMapController, dark: Boolean) {
    var brightness = 0.0
    val deadline = android.os.SystemClock.elapsedRealtime() + 15_000
    while (android.os.SystemClock.elapsedRealtime() < deadline) {
      val bitmap = snapshot(controller)
      var sum = 0L; var count = 0
      for (y in 0 until bitmap.height step 16) for (x in 0 until bitmap.width step 16) {
        val color = bitmap.getPixel(x, y)
        sum += (Color.red(color) + Color.green(color) + Color.blue(color)) / 3; count++
      }
      brightness = sum.toDouble() / count
      bitmap.recycle()
      if (if (dark) brightness < 80 else brightness > 190) return
      android.os.SystemClock.sleep(100)
    }
    fail("Native map appearance dark=$dark, mean brightness=$brightness")
  }

  @Test fun nativeLayersRenderAreasAndRealFixDotsAndThemeKeepsCamera() {
    val controller = HeatmarkMapController()
    compose.runOnUiThread { compose.activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    compose.setContent { YourHeatmapsTheme { HeatmarkMap(controller, Modifier.fillMaxSize()) } }
    compose.waitUntil(30_000) { controller.loaded || controller.error != null }
    assertNull(controller.error)
    val time = System.currentTimeMillis()
    val cell = HeatCell(GridCell(37.775, -122.419), 4 * 60 * 60_000L)
    val fixes = (0..2).map { index -> LocationSampleEntity(id = index + 1L, visitId = 1,
      latitude = 37.775, longitude = -122.419 + index * .0002, accuracyMeters = 2f,
      timestampMs = time - 10_000 + index * 5_000, sessionStartedAtMs = time - 10_000) }
    val trail = buildMovementTrail(fixes, time).dots
    var tapped: HeatCell? = null
    compose.runOnIdle {
      // Provider labels/icons can contain our palette. Isolate glyph pixel counts
      // from unrelated live cartography while retaining the real map renderer.
      controller.style!!.layers.filterIsInstance<SymbolLayer>().forEach {
        it.setProperties(visibility("none"))
      }
      controller.onCellTap = { tapped = it }
      controller.toggleTrails()
      controller.update(listOf(cell), null, false, trail = trail)
      controller.map!!.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder()
        .target(LatLng(37.775, -122.419)).zoom(16.0).bearing(25.0).tilt(20.0).build()))
    }
    awaitGlyphs(controller, DwellSpectrum, 49, "Actual visit glyph pixels")
    compose.onRoot().performTouchInput { click(center) }
    compose.waitUntil(5_000) { tapped != null }
    assertEquals(cell, tapped)
    var before: CameraPosition? = null
    val dark = compose.activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    awaitAppearance(controller, dark)
    compose.runOnIdle {
      before = controller.map!!.cameraPosition
      controller.setDarkTheme(!dark)
    }
    compose.waitUntil(30_000) { controller.loaded || controller.error != null }
    assertNull(controller.error)
    awaitAppearance(controller, !dark)
    compose.runOnIdle { controller.setDarkTheme(dark) }
    compose.waitUntil(30_000) { controller.loaded || controller.error != null }
    assertNull(controller.error)
    awaitAppearance(controller, dark)
    compose.runOnIdle {
      val after = controller.map!!.cameraPosition
      val previous = checkNotNull(before)
      assertEquals(previous.zoom, after.zoom, .001)
      assertEquals(previous.bearing, after.bearing, .001)
      assertEquals(previous.tilt, after.tilt, .001)
      assertEquals(previous.target!!.latitude, after.target!!.latitude, .000001)
      assertEquals(previous.target!!.longitude, after.target!!.longitude, .000001)
      controller.toggleHeat()
      controller.toggleTrails()
    }
    // The path is 85% opaque: match the rendered blend, not its unblended paint.
    val routeColors = listOf("#6C95D4", "#387BD2")
    awaitGlyphs(controller, routeColors, 3, "Actual movement fix pixels")
    compose.runOnIdle { controller.toggleTrails() }
    awaitGlyphs(controller, DwellSpectrum + routeColors, 0, "Hidden layers leave no glyphs")
  }

  @Test fun savedPlaceHasGeographicBoundaryOfflineLabelAndNativeTapTarget() {
    val controller = HeatmarkMapController()
    controller.setMapStyle(OFFLINE_OVERVIEW_STYLE)
    val place = NamedPlaceEntity(id=42,name="House",latitude=6.5,longitude=3.4,radiusMeters=100.0)
    val tapped = AtomicReference<NamedPlaceEntity>()
    compose.setContent { YourHeatmapsTheme { HeatmarkMap(controller, Modifier.fillMaxSize()) } }
    compose.waitUntil(30_000) { controller.loaded || controller.error != null }
    assertNull(controller.error)
    compose.runOnIdle {
      controller.onPlaceTap = { tapped.set(it) }
      controller.update(emptyList(),null,false,places=listOf(place))
      controller.map!!.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(6.5,3.4),17.0))
      assertNotNull(controller.style!!.getLayer("heatmark-place-boundary-fill"))
      assertNotNull(controller.style!!.getLayer("heatmark-place-boundary-line"))
      assertNotNull(controller.style!!.getLayer("heatmark-places-labels"))
    }
    var markerReady = false
    compose.waitUntil(15_000) {
      compose.runOnIdle {
        val map=controller.map!!
        markerReady=map.queryRenderedFeatures(map.projection.toScreenLocation(LatLng(6.5,3.4)),
          "heatmark-places-points").any { it.getNumberProperty("placeId").toLong() == 42L }
      }
      markerReady
    }
    val bearingPoint=geographicAccuracyRing(LiveLocation(6.5,3.4,95f,0)).first()
    compose.runOnIdle {
      val map=controller.map!!
      val edge=map.queryRenderedFeatures(map.projection.toScreenLocation(LatLng(bearingPoint.second,bearingPoint.first)),
        "heatmark-place-boundary-fill")
      assertTrue(edge.any { it.getNumberProperty("radiusMeters").toDouble() == 100.0 })
    }
    compose.onRoot().performTouchInput { click(center) }
    compose.waitUntil(5_000) { tapped.get() != null }
    assertEquals(place,tapped.get())
    compose.runOnIdle {
      controller.rememberCamera()
      assertEquals(17.0,controller.lastCameraPosition!!.zoom,.001)
    }
  }
}
