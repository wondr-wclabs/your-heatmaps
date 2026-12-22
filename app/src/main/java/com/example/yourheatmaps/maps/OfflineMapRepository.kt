package com.example.yourheatmaps.maps

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.core.net.toUri
import com.example.yourheatmaps.commitEdit
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.*
import java.io.File
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.UnknownHostException
import okhttp3.Request
import java.util.UUID

/** App-owned downloads; Room tracking never depends on this map/network subsystem. */
class OfflineMapRepository(context: Context) {
  private val context = context.applicationContext
  private val preferences = this.context.getSharedPreferences("offline_maps", Context.MODE_PRIVATE)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val handler = Handler(Looper.getMainLooper())
  private val connectivity = this.context.getSystemService(ConnectivityManager::class.java)
  private val manager: OfflineManager
  private val regions = mutableMapOf<Long, OfflineRegion>()
  private val resumeRequests = mutableMapOf<Long, Job>()
  private var refreshing = false
  @Volatile private var metadataCall: okhttp3.Call? = null
  private val styles = File(this.context.filesDir, "offline-map-styles").apply { mkdirs() }
  private val mutable = MutableStateFlow(OfflineMapsState(offlineOnly = preferences.getBoolean("only", false)))
  val state = mutable.asStateFlow()

  private val networkCallback = object : ConnectivityManager.NetworkCallback() {
    override fun onAvailable(network: Network) { handler.post { updateConnectivity() } }
    override fun onLost(network: Network) { handler.post { updateConnectivity() } }
    override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
      handler.post { updateConnectivity() }
    }
  }

  init {
    MapLibre.getInstance(this.context)
    MapNetwork.configure()
    manager = OfflineManager.getInstance(this.context)
    connectivity.registerDefaultNetworkCallback(networkCallback)
    updateConnectivity()
    refresh()
  }

  private fun updateConnectivity() {
    val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
    val available = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    mutable.value = mutable.value.copy(networkAvailable = available)
    // Restrict only MapLibre, never phone radios, satellite GPS or the tracking service.
    MapLibre.setConnected(if (mutable.value.mapIsOffline) false else null)
    if (mutable.value.mapIsOffline) {
      metadataCall?.cancel()
      regions.keys.toList().forEach(::pause)
    }
  }

  fun setOfflineOnly(value: Boolean) {
    if (!preferences.commitEdit { putBoolean("only", value) }) {
      mutable.value = mutable.value.copy(error = "Couldn't save the offline setting."); return
    }
    mutable.value = mutable.value.copy(offlineOnly = value, error = null)
    updateConnectivity()
  }

  fun refresh() {
    if (refreshing) return
    refreshing = true
    mutable.value = mutable.value.copy(loading = true, error = null)
    manager.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
      override fun onList(offlineRegions: Array<OfflineRegion>?) {
        offlineRegions.orEmpty().forEach { region ->
          val pack = decode(region) ?: return@forEach
          if (!regions.containsKey(region.id)) {
            regions[region.id] = region
            mutable.value = mutable.value.copy(packs = mutable.value.packs + pack)
            observe(region)
          }
        }
        mutable.value = mutable.value.copy(loading = false)
        refreshing = false
      }
      override fun onError(error: String) { refreshing = false; mutable.value = mutable.value.copy(loading = false,
        error = "Couldn't read downloaded maps. Retry without deleting your history.") }
    })
  }

  private fun styleFile(name: String): File {
    require(name.matches(Regex("[a-f0-9-]{36}\\.json")))
    return File(styles, name)
  }

  private fun decode(region: OfflineRegion): OfflineMapPack? = runCatching {
    val metadata = JSONObject(String(region.metadata, Charsets.UTF_8))
    if (metadata.optString("owner") != "heatmark-v1") return null
    val file = styleFile(metadata.getString("file"))
    val bounds = checkNotNull(region.definition.bounds)
    OfflineMapPack(region.id, metadata.getString("name"), OfflineBounds(bounds.latitudeSouth,
      bounds.longitudeWest, bounds.latitudeNorth, bounds.longitudeEast), Uri.fromFile(file).toString(),
      maxZoom = (region.definition as OfflineTilePyramidRegionDefinition).maxZoom,
      problem = if (file.isFile) null else "Saved map definition missing. Remove this area and download again.")
  }.getOrNull()

  private fun replace(id: Long, change: (OfflineMapPack) -> OfflineMapPack) {
    mutable.value = mutable.value.copy(packs = mutable.value.packs.map { if (it.id == id) change(it) else it })
  }

  private fun acceptStatus(region: OfflineRegion, status: OfflineRegionStatus) {
    if (regions[region.id] !== region) return
    val downloading = status.downloadState == OfflineRegion.STATE_ACTIVE
    // SDK isComplete compares counts only; the initial required count is a lower
    // bound until tiles/glyphs have been discovered. Never call that "Ready".
    val definitionExists = mutable.value.packs.find { it.id == region.id }?.let {
      File(checkNotNull(it.styleUri.toUri().path)).isFile
    } == true
    val complete = definitionExists && offlineResourcesComplete(status.completedResourceCount,
      status.requiredResourceCount, status.isRequiredResourceCountPrecise)
    val otherBytes = mutable.value.packs.filter { it.id != region.id }.sumOf { it.bytes }
    val limited = status.completedResourceSize >= MAX_PACK_BYTES || otherBytes + status.completedResourceSize >= MAX_TOTAL_MAP_BYTES
    if (downloading && (complete || limited)) region.setDownloadState(OfflineRegion.STATE_INACTIVE)
    replace(region.id) { it.copy(complete = complete, downloading = downloading && !complete && !limited,
      bytes = status.completedResourceSize, completedResources = status.completedResourceCount,
      requiredResources = status.requiredResourceCount, preciseCount = status.isRequiredResourceCountPrecise,
      problem = if (complete) null else if (limited) "Storage limit reached. Remove this partial area and choose a smaller radius." else it.problem) }
  }

  private fun observe(region: OfflineRegion) {
    region.setDeliverInactiveMessages(true)
    region.setObserver(object : OfflineRegion.OfflineRegionObserver {
      override fun onStatusChanged(status: OfflineRegionStatus) { acceptStatus(region, status) }
      override fun onError(error: OfflineRegionError) {
        if (regions[region.id] !== region || mutable.value.packs.find { it.id == region.id }?.complete == true) return
        region.setDownloadState(OfflineRegion.STATE_INACTIVE)
        replace(region.id) { it.copy(downloading = false,
          problem = "Download interrupted (${error.reason}: ${error.message.take(120)}). Stored progress is kept; reconnect and resume.") }
      }
      override fun mapboxTileCountLimitExceeded(limit: Long) {
        region.setDownloadState(OfflineRegion.STATE_INACTIVE)
        replace(region.id) { it.copy(downloading = false, problem = "Tile limit reached. Choose a smaller area.") }
      }
    })
    region.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
      override fun onStatus(status: OfflineRegionStatus?) { status?.let { acceptStatus(region, it) } }
      override fun onError(error: String?) { replace(region.id) { it.copy(problem = "Couldn't read download progress.") } }
    })
  }

  fun download(name: String, latitude: Double, longitude: Double, radiusKm: Int) {
    if (mutable.value.creating || mutable.value.loading) return
    scope.launch {
      var file: File? = null
      try {
        require(!mutable.value.mapIsOffline) { "Connect to the internet and turn off downloaded-maps-only before downloading." }
        require(mutable.value.packs.size < MAX_MAP_PACKS) { "Remove an unused map first (maximum 10 areas)." }
        require(mutable.value.packs.sumOf { it.bytes } < MAX_TOTAL_MAP_BYTES) { "Downloaded maps reached the 1 GB storage limit." }
        val label = name.trim()
        require(label.isNotEmpty() && label.length <= 80) { "Name this area using 1–80 characters." }
        val bounds = offlineBounds(latitude, longitude, radiusKm)
        require(StatFs(context.filesDir.path).availableBytes >= MAX_PACK_BYTES + 100L * 1024 * 1024) {
          "Free at least 350 MB of storage before downloading another area."
        }
        mutable.value = mutable.value.copy(creating = true, error = null)
        val destination = styleFile("${UUID.randomUUID()}.json")
        file = destination
        val style = withContext(Dispatchers.IO) { preparePinnedStyle() }
        withContext(Dispatchers.IO) { destination.writeText(style) }
        val metadata = JSONObject().put("owner", "heatmark-v1").put("name", label).put("file", destination.name)
          .put("radiusKm", radiusKm).toString().toByteArray()
        val styleUrl = Uri.fromFile(destination).toString()
        // Native offline downloads use the network file source, not the asset/
        // filesystem renderer. Seed these real local resources before creating
        // the region; its downloader then protects them alongside fetched tiles.
        manager.putResourceWithUrl(styleUrl, style.toByteArray(Charsets.UTF_8), 0,
          4_102_444_800L, null, false)
        val world = withContext(Dispatchers.IO) { context.assets.open("heatmark/world.geojson").use { it.readBytes() } }
        manager.putResourceWithUrl("asset://heatmark/world.geojson", world, 0,
          4_102_444_800L, null, false)
        val definition = OfflineTilePyramidRegionDefinition(styleUrl,
          LatLngBounds.from(bounds.north, bounds.east, bounds.south, bounds.west), 0.0, 16.0, 1f, false)
        val createdFile = destination
        manager.createOfflineRegion(definition, metadata, object : OfflineManager.CreateOfflineRegionCallback {
          override fun onCreate(offlineRegion: OfflineRegion) {
            val pack = decode(offlineRegion)
            if (pack == null) {
              mutable.value = mutable.value.copy(creating = false, error = "Couldn't open the downloaded map definition."); return
            }
            regions[offlineRegion.id] = offlineRegion
            mutable.value = mutable.value.copy(creating = false, packs = mutable.value.packs + pack)
            observe(offlineRegion)
            if (!mutable.value.mapIsOffline) offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
          }
          override fun onError(error: String) {
            createdFile.delete()
            mutable.value = mutable.value.copy(creating = false, error = "Couldn't create this map download. Please retry.")
          }
        })
      } catch (cancelled: CancellationException) { throw cancelled }
      catch (error: Exception) {
        file?.delete()
        mutable.value = mutable.value.copy(creating = false, error = error.message ?: "Couldn't start the map download.")
      }
    }
  }

  /** Pin each pack to its tile edition so future provider updates cannot replace its tile URLs. */
  private suspend fun preparePinnedStyle(): String {
    // A short DNS failure is negatively cached by Android. Retry with a bounded
    // delay, using normal system DNS/TLS; never hard-code an IP or bypass TLS.
    repeat(3) { attempt ->
      try { return pinnedStyle() }
      catch (error: UnknownHostException) {
        if (attempt == 2 || mutable.value.mapIsOffline) throw error
        delay(6_000)
      }
    }
    error("Couldn't resolve the map provider.")
  }

  private fun pinnedStyle(): String {
    val call = MapNetwork.client.newCall(Request.Builder().url("https://tiles.openfreemap.org/planet").build())
    metadataCall = call
    val tileJson = try {
      check(!mutable.value.mapIsOffline) { "Download stopped. Connect and turn off downloaded-maps-only to retry." }
      call.execute().use { response ->
      check(response.code == 200) { "The map provider is unavailable. Retry later." }
      val bytes = checkNotNull(response.body).byteStream().use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
          val count = input.read(buffer)
          if (count < 0) break
          require(output.size() + count <= 1_000_000) { "Unexpected map metadata size." }
          output.write(buffer, 0, count)
        }
        output.toByteArray()
      }
      JSONObject(String(bytes, Charsets.UTF_8))
      }
    } finally {
      if (metadataCall === call) metadataCall = null
    }
    val tiles = tileJson.getJSONArray("tiles")
    require(tiles.length() in 1..4)
    for (i in 0 until tiles.length()) {
      val raw = tiles.getString(i)
      val uri = URI(raw.replace("{z}", "0").replace("{x}", "0").replace("{y}", "0"))
      require(uri.scheme == "https" && uri.host == "tiles.openfreemap.org" && raw.contains("{z}/{x}/{y}")) {
        "Unexpected map tile endpoint."
      }
    }
    val style = JSONObject(context.assets.open("heatmark/atlas.json").bufferedReader().use { it.readText() })
    style.getJSONObject("sources").put("streets", JSONObject().put("type", "vector").put("tiles", tiles)
      .put("minzoom", tileJson.optInt("minzoom", 0)).put("maxzoom", tileJson.optInt("maxzoom", 14).coerceAtMost(16))
      .put("attribution", "© OpenStreetMap contributors | © OpenMapTiles | OpenFreeMap"))
    return style.toString()
  }

  fun pause(id: Long) {
    resumeRequests.remove(id)?.cancel()
    regions[id]?.setDownloadState(OfflineRegion.STATE_INACTIVE)
    replace(id) { it.copy(downloading = false) }
  }
  fun resume(id: Long) {
    if (mutable.value.mapIsOffline) {
      mutable.value = mutable.value.copy(error = "Connect and turn off downloaded-maps-only to resume."); return
    }
    val pack = mutable.value.packs.find { it.id == id } ?: return
    if (pack.complete || resumeRequests[id]?.isActive == true) return
    if (pack.bytes >= MAX_PACK_BYTES || mutable.value.packs.sumOf { it.bytes } >= MAX_TOTAL_MAP_BYTES) return
    // Re-seed the immutable local style on resume in case ambient cache evicted
    // it before a partial region had protected it. Read off the UI thread.
    resumeRequests[id] = scope.launch {
      try {
        val style = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(pack.styleUri.toUri())!!.use { it.readBytes() } }
        val world = withContext(Dispatchers.IO) { context.assets.open("heatmark/world.geojson").use { it.readBytes() } }
        manager.putResourceWithUrl(pack.styleUri, style, 0, 4_102_444_800L, null, false)
        manager.putResourceWithUrl("asset://heatmark/world.geojson", world, 0, 4_102_444_800L, null, false)
        replace(id) { it.copy(problem = null) }
        if (!mutable.value.mapIsOffline) regions[id]?.setDownloadState(OfflineRegion.STATE_ACTIVE)
      } catch (cancelled: CancellationException) { throw cancelled }
      catch (_: Exception) { replace(id) { it.copy(problem = "Couldn't read the saved map definition. Remove it and download again.") } }
      finally { if (resumeRequests[id] === coroutineContext[Job]) resumeRequests.remove(id) }
    }
  }
  fun remove(id: Long) {
    val region = regions[id] ?: return
    resumeRequests.remove(id)?.cancel()
    val file = runCatching { styleFile(JSONObject(String(region.metadata)).getString("file")) }.getOrNull()
    region.setDownloadState(OfflineRegion.STATE_INACTIVE)
    region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
      override fun onDelete() {
        regions.remove(id); file?.delete()
        mutable.value = mutable.value.copy(packs = mutable.value.packs.filterNot { it.id == id })
      }
      override fun onError(error: String) { mutable.value = mutable.value.copy(error = "Couldn't remove the map. Your tracking history is unchanged.") }
    })
  }

  /** Only for isolated test owners; the application instance lives for the process. */
  fun close() {
    metadataCall?.cancel()
    connectivity.unregisterNetworkCallback(networkCallback)
    regions.values.forEach { it.setDownloadState(OfflineRegion.STATE_INACTIVE); it.setObserver(null) }
    scope.cancel()
    MapLibre.setConnected(null)
  }
}
