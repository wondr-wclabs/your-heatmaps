package com.example.yourheatmaps.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.yourheatmaps.data.*
import com.example.yourheatmaps.data.db.NamedPlaceEntity
import com.example.yourheatmaps.maps.*
import com.example.yourheatmaps.theme.YourHeatmapsTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.style.sources.VectorSource
import java.util.concurrent.atomic.AtomicReference
import android.graphics.Bitmap

/** No fixtures enter Room. Restricts map networking only, never the phone radios. */
@RunWith(AndroidJUnit4::class)
class OfflineMapTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private fun snapshot(controller: HeatmarkMapController): Bitmap {
    val image = AtomicReference<Bitmap>()
    compose.runOnIdle { controller.map!!.snapshot { image.set(it) } }
    compose.waitUntil(15_000) { image.get() != null }
    assertTrue(image.get().width > 0)
    return image.get()
  }
  @Test fun bundledOverviewAndUnicodePersonalLabelsLoadWithoutMapNetwork() {
    val controller = HeatmarkMapController()
    compose.runOnUiThread {
      MapLibre.getInstance(compose.activity)
      MapLibre.setConnected(false)
      controller.setMapStyle(OFFLINE_OVERVIEW_STYLE)
    }
    try {
      compose.setContent { YourHeatmapsTheme { HeatmarkMap(controller, Modifier.fillMaxSize()) } }
      compose.waitUntil(30_000) { controller.loaded || controller.error != null }
      assertNull(controller.error); assertTrue(controller.loaded)
      compose.runOnIdle {
        controller.update(listOf(HeatCell(GridCell(6.501, 3.301), 60_000)), null, false,
          places = listOf(NamedPlaceEntity(id = 900, name = "Ilé · 家", latitude = 6.501,
            longitude = 3.301, radiusMeters = 100.0)))
        controller.map!!.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(6.501, 3.301), 15.0))
        assertNotNull(controller.style!!.getImage("heatmark-place-900-true-Ilé · 家-100.0-#6DBFA5") ?:
          controller.style!!.getImage("heatmark-place-900-false-Ilé · 家-100.0-#267661"))
        assertNull(controller.style!!.getSource("streets"))
      }
      snapshot(controller).recycle()
    } finally { compose.runOnUiThread { MapLibre.setConnected(null) } }
  }
  @Test fun realLocalAreaDownloadSurvivesRepositoryRestartAndMapNetworkDisabled() {
    var repository: OfflineMapRepository? = null
    var packId: Long? = null
    var previousOfflineOnly = false
    val name = "Device test ${System.currentTimeMillis()}"
    val controller = HeatmarkMapController()
    controller.setMapStyle(OFFLINE_OVERVIEW_STYLE)
    // Downloads are an app-open workflow: attach a real visible window before
    // requesting network resources (important for HONOR foreground policies).
    compose.setContent { YourHeatmapsTheme { HeatmarkMap(controller, Modifier.fillMaxSize()) } }
    compose.waitUntil(30_000) { controller.loaded || controller.error != null }
    assertNull(controller.error)
    compose.runOnUiThread {
      compose.activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      repository = OfflineMapRepository(compose.activity)
      previousOfflineOnly = repository!!.state.value.offlineOnly
      repository!!.setOfflineOnly(false)
    }
    try {
      compose.waitUntil(15_000) { !repository!!.state.value.loading }
      assertTrue("Internet needed for initial download", repository!!.state.value.networkAvailable)
      compose.runOnUiThread { repository!!.download(name, 37.775, -122.419, 1) }
      compose.waitUntil(90_000) { repository!!.state.value.error != null || repository!!.state.value.packs.any { it.name == name } }
      packId = repository!!.state.value.packs.find { it.name == name }?.id
      assertNotNull(repository!!.state.value.error ?: "Created native region", packId)
      // Exercise a real interrupted download, not just reading an already-ready pack.
      compose.runOnUiThread {
        repository!!.pause(packId!!)
        repository!!.close()
        repository = OfflineMapRepository(compose.activity)
      }
      compose.waitUntil(15_000) { !repository!!.state.value.loading && repository!!.state.value.packs.any { it.id == packId } }
      compose.runOnUiThread { repository!!.resume(packId!!) }
      var loggedAt = 0L
      compose.waitUntil(240_000) {
        val state = repository!!.state.value
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - loggedAt > 5_000) {
          loggedAt = now
          android.util.Log.i("HeatmarkOfflineTest", "creating=${state.creating}, online=${state.networkAvailable}, error=${state.error}, packs=${state.packs.map { "${it.completedResources}/${it.requiredResources} precise=${it.preciseCount} active=${it.downloading} bytes=${it.bytes} error=${it.problem}" }}")
        }
        packId = state.packs.find { it.name == name }?.id ?: packId
        state.error != null || state.packs.any { it.name == name && (it.complete || it.problem != null) }
      }
      val pack = repository!!.state.value.packs.firstOrNull { it.name == name }
      assertNull(repository!!.state.value.error)
      assertNotNull("Region created", pack)
      assertNull("Native progress: $pack", pack!!.problem)
      assertTrue("Actual native region completed: $pack", pack.complete)
      assertTrue(pack.bytes > 0); assertTrue(pack.completedResources > 0)
      compose.runOnUiThread {
        repository!!.close()
        repository = OfflineMapRepository(compose.activity)
        repository!!.setOfflineOnly(true)
      }
      compose.waitUntil(15_000) { repository!!.state.value.packs.any { it.id == packId && it.complete } }
      compose.runOnUiThread { controller.setMapStyle(pack.styleUri) }
      compose.waitUntil(30_000) { controller.loaded || controller.error != null }
      assertNull(controller.error); assertTrue(controller.loaded)
      compose.runOnIdle {
        assertNotNull(controller.style!!.getSourceAs<VectorSource>("streets"))
        assertFalse(MapLibre.isConnected())
        controller.map!!.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(37.775, -122.419), 15.0))
      }
      // Compare actual cached vector rendering with the same camera's overview.
      // A nonempty snapshot/source alone would not prove street tiles were drawn.
      val deadline = android.os.SystemClock.elapsedRealtime() + 20_000
      var detail = snapshot(controller)
      compose.runOnUiThread { controller.setMapStyle(OFFLINE_OVERVIEW_STYLE) }
      compose.waitUntil(15_000) { controller.loaded }
      android.os.SystemClock.sleep(500)
      val overview = snapshot(controller)
      compose.runOnUiThread { controller.setMapStyle(pack.styleUri) }
      compose.waitUntil(15_000) { controller.loaded }
      var different = 0
      while (android.os.SystemClock.elapsedRealtime() < deadline) {
        detail.recycle(); detail = snapshot(controller)
        different = 0
        for (y in overview.height / 3 until overview.height - 64 step 3) {
          for (x in 64 until overview.width - 64 step 3) {
            val a = detail.getPixel(x, y); val b = overview.getPixel(x, y)
            val delta = kotlin.math.abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) +
              kotlin.math.abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)) +
              kotlin.math.abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b))
            if (delta > 25) different++
          }
        }
        if (different > 1000) break
        android.os.SystemClock.sleep(100)
      }
      overview.recycle(); detail.recycle()
      assertTrue("Cached street detail rendered, distinct interior samples=$different", different > 1000)
      compose.runOnUiThread { assertNull(controller.error); assertFalse(MapLibre.isConnected()) }
    } finally {
      compose.runOnUiThread {
        packId?.let { repository!!.remove(it) }
        repository!!.setOfflineOnly(previousOfflineOnly)
      }
      if (packId != null) compose.waitUntil(15_000) { repository!!.state.value.packs.none { it.id == packId } }
      compose.runOnUiThread { repository?.close() }
    }
  }
}
