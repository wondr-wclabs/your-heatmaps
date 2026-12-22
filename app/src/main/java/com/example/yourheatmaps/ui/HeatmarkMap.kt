package com.example.yourheatmaps.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import android.os.Bundle
import android.os.Build
import android.view.Gravity
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.yourheatmaps.data.HeatCell
import com.example.yourheatmaps.data.LiveLocation
import com.example.yourheatmaps.data.ResolvedPlace
import com.example.yourheatmaps.data.geographicAccuracyRing
import com.example.yourheatmaps.data.distanceMeters
import com.example.yourheatmaps.data.db.NamedPlaceEntity
import com.example.yourheatmaps.data.db.LocationSampleEntity
import com.example.yourheatmaps.maps.ONLINE_ATLAS_STYLE
import com.example.yourheatmaps.maps.MapNetwork
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.*
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyValue
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.hypot

private const val HEAT_SOURCE = "heatmark-dwell"
private const val HEAT_LAYER = "heatmark-dots"
private const val HEAT_AREA_SOURCE = "heatmark-visit-areas"
private const val HEAT_AREA_LAYER = "heatmark-area-fill"
private const val TRAIL_SOURCE = "heatmark-movement-fixes"
private const val POSITION_SOURCE = "heatmark-position"
private const val ACCURACY_SOURCE = "heatmark-accuracy"
private const val PLACES_SOURCE = "heatmark-places"
private const val PLACES_AREA_SOURCE = "heatmark-place-boundaries"

class HeatmarkMapController {
  var map: MapLibreMap? = null
  var style: Style? = null
  var loaded by mutableStateOf(false)
  var error by mutableStateOf<String?>(null)
  var showHeat by mutableStateOf(true)
  var showTexture by mutableStateOf(true)
  var showTrails by mutableStateOf(true)
  private var darkTheme = true
  private val stippleImageId get() = if (darkTheme) "heatmark-stipple-dark" else "heatmark-stipple-light"
  private var styleGeneration = 0
  private var styleUri = ONLINE_ATLAS_STYLE
  private val placeImages = mutableSetOf<String>()
  var cameraLatitude by mutableDoubleStateOf(0.0)
    private set
  var cameraLongitude by mutableDoubleStateOf(0.0)
    private set
  var cameraZoom by mutableDoubleStateOf(1.6)
    private set
  var bearing by mutableDoubleStateOf(0.0)
  var locationScreenPoint by mutableStateOf<Offset?>(null)
    private set
  private var initialPositionSet = false
  private var cells = emptyList<HeatCell>()
  private var renderedCells = emptyList<HeatCell>()
  private var location: LiveLocation? = null
  private var fresh = false
  private var places = emptyList<NamedPlaceEntity>()
  private var resolvedPlaces = emptyList<ResolvedPlace>()
  private var currentPlace: ResolvedPlace? = null
  private var trail = emptyList<LocationSampleEntity>()
  private var pixelRatio = 1f
  var onCellTap: (HeatCell) -> Unit = {}
  var onPlaceTap: (NamedPlaceEntity) -> Unit = {}
  var lastCameraPosition: CameraPosition? = null
    private set
  private var selectedPlaceId: Long? = null
  fun selectPlace(id: Long?) { selectedPlaceId = id; render() }
  fun focusPlace(place: NamedPlaceEntity) {
    selectPlace(place.id)
    map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(place.latitude, place.longitude),
      when { place.radiusMeters <= 100 -> 17.0; place.radiusMeters <= 400 -> 16.0; else -> 14.5 }))
  }
  fun rememberCamera() {
    lastCameraPosition = map?.cameraPosition
    lastCameraPosition?.let {
      cameraLatitude = it.target?.latitude ?: cameraLatitude
      cameraLongitude = it.target?.longitude ?: cameraLongitude
      cameraZoom = it.zoom
    }
  }

  fun locate() {
    location?.let { map?.animateCamera(CameraUpdateFactory.newLatLngZoom(
      LatLng(it.latitude, it.longitude), 15.0)) }
  }
  fun zoom(amount: Double) { map?.animateCamera(CameraUpdateFactory.zoomBy(amount)) }
  fun north() { map?.animateCamera(CameraUpdateFactory.newCameraPosition(
    CameraPosition.Builder(map?.cameraPosition).bearing(0.0).tilt(0.0).build())) }
  fun toggleHeat() { showHeat = !showHeat; render() }
  fun toggleTexture() { showTexture = !showTexture; applyTexture() }
  fun toggleTrails() { showTrails = !showTrails; render() }
  fun setDarkTheme(dark: Boolean) {
    if (darkTheme == dark) return
    darkTheme = dark
    // Restyle the active atlas in place. Reloading a native style during a live
    // uiMode change can retain stale pattern textures on the HONOR renderer.
    style?.let { applyAppearance(it); render() }
  }
  fun retry() { loadStyle() }
  fun setMapStyle(uri: String) {
    if (styleUri == uri) return
    styleUri = uri
    if (map != null) loadStyle()
  }

  fun attach(map: MapLibreMap, restored: Boolean, pixelRatio: Float) {
    this.map = map
    this.pixelRatio = pixelRatio.coerceAtLeast(1f)
    initialPositionSet = restored
    map.uiSettings.apply {
      setAllGesturesEnabled(true)
      isHorizontalScrollGesturesEnabled = true
      isDisableRotateWhenScaling = false
      isCompassEnabled = false
      isLogoEnabled = false
      isAttributionEnabled = true
      attributionGravity = Gravity.TOP or Gravity.START
      setAttributionMargins(16, 150, 0, 0)
      setAttributionTintColor(android.graphics.Color.LTGRAY)
    }
    map.addOnCameraIdleListener {
      bearing = map.cameraPosition.bearing
      cameraLatitude = map.cameraPosition.target?.latitude ?: 0.0
      cameraLongitude = map.cameraPosition.target?.longitude ?: 0.0
      cameraZoom = map.cameraPosition.zoom
      render()
    }
    map.addOnCameraMoveListener {
      bearing = map.cameraPosition.bearing
      updateScreenPosition()
    }
    map.addOnMapClickListener { coordinate ->
      if (!loaded) return@addOnMapClickListener false
      val placeHit = map.queryRenderedFeatures(map.projection.toScreenLocation(coordinate),
        "heatmark-places-labels", "heatmark-places-points", "heatmark-place-boundary-line").firstOrNull()
      val place = placeHit?.takeIf { it.hasProperty("placeId") }?.getNumberProperty("placeId")?.toLong()
        ?.let { id -> places.find { it.id == id } }
      if (place != null) { selectPlace(place.id); onPlaceTap(place); return@addOnMapClickListener true }
      if (!showHeat) return@addOnMapClickListener false
      val hits = map.queryRenderedFeatures(map.projection.toScreenLocation(coordinate), HEAT_LAYER, HEAT_AREA_LAYER)
      val hit = hits.firstOrNull()
      if (hit != null) {
        val lat = hit.getNumberProperty("lat").toDouble()
        val lng = hit.getNumberProperty("lng").toDouble()
        renderedCells.find { it.cell.lat == lat && it.cell.lng == lng }?.let(onCellTap)
      }
      // Some native renderers show the glyph but return no feature hits. Use the
      // same geographic footprint as the visible area, not a screen-size guess.
      val area = if (hit == null) renderedCells.minByOrNull {
        distanceMeters(coordinate.latitude, coordinate.longitude, it.cell.lat, it.cell.lng)
      }?.takeIf {
        distanceMeters(coordinate.latitude, coordinate.longitude, it.cell.lat, it.cell.lng) <= DWELL_AREA_RADIUS_METERS
      } else null
      area?.let(onCellTap)
      hit != null || area != null
    }
    loadStyle()
  }

  private fun loadStyle() {
    val generation = ++styleGeneration
    val canvasColor = if (darkTheme) "#09090B" else "#F1F5F4"
    val labelColor = if (darkTheme) "#94A3B8" else "#52656F"
    loaded = false
    error = null
    style = null
    map?.setStyle(Style.Builder().fromUri(styleUri)) { style ->
      if (generation != styleGeneration || map == null) return@setStyle
      this.style = style
      placeImages.clear()
      map?.uiSettings?.setAttributionTintColor(android.graphics.Color.parseColor(labelColor))
      style.addSource(GeoJsonSource(HEAT_AREA_SOURCE, FeatureCollection.fromFeatures(emptyArray<Feature>())))
      style.addSource(GeoJsonSource(PLACES_AREA_SOURCE, FeatureCollection.fromFeatures(emptyArray<Feature>())))
      style.addLayer(FillLayer("heatmark-place-boundary-fill", PLACES_AREA_SOURCE).withProperties(
        fillColor(get("color")), fillOpacity(.06f),
      ))
      style.addLayer(LineLayer("heatmark-place-boundary-line", PLACES_AREA_SOURCE).withProperties(
        lineColor(get("color")), lineWidth(get("width")), lineOpacity(.8f), lineDasharray(arrayOf(3f,2f)),
      ))
      style.addLayer(FillLayer(HEAT_AREA_LAYER, HEAT_AREA_SOURCE).withProperties(
        fillColor(get("color")), fillOpacity(.06f),
      ))
      style.addLayer(LineLayer("heatmark-area-circumference", HEAT_AREA_SOURCE).withProperties(
        lineColor(get("color")), lineOpacity(.35f), lineWidth(.8f),
      ))
      style.addSource(GeoJsonSource(HEAT_SOURCE, FeatureCollection.fromFeatures(emptyArray<Feature>())))
      style.addLayer(CircleLayer(HEAT_LAYER, HEAT_SOURCE).withProperties(
        circleColor(get("color")), circleRadius(get("radius")), circleOpacity(0.95f),
        circleStrokeWidth(0.4f), circleStrokeColor(canvasColor),
        circlePitchAlignment("map"), circlePitchScale("map"),
      ))
      style.addSource(GeoJsonSource(TRAIL_SOURCE, FeatureCollection.fromFeatures(emptyArray<Feature>())))
      style.addLayer(CircleLayer("heatmark-movement-dots", TRAIL_SOURCE).withProperties(
        circleColor(if (darkTheme) "#7EAEF7" else "#1766CC"), circleRadius(2.2f), circleOpacity(.85f),
        circleStrokeWidth(.7f), circleStrokeColor(canvasColor), circlePitchAlignment("map"), circlePitchScale("map"),
      ))
      style.addSource(GeoJsonSource(POSITION_SOURCE, FeatureCollection.fromFeatures(emptyArray<Feature>())))
      style.addSource(GeoJsonSource(ACCURACY_SOURCE, FeatureCollection.fromFeatures(emptyArray<Feature>())))
      style.addLayer(FillLayer("heatmark-accuracy", ACCURACY_SOURCE).withProperties(
        fillColor("#3B82F6"), fillOpacity(.12f), fillOutlineColor("#3B82F6"),
      ))
      style.addSource(GeoJsonSource(PLACES_SOURCE, FeatureCollection.fromFeatures(emptyArray<Feature>())))
      style.addLayer(CircleLayer("heatmark-places-points", PLACES_SOURCE).withProperties(
        circleColor(get("color")), circleRadius(6f), circleStrokeWidth(2f), circleStrokeColor(canvasColor),
      ))
      style.addLayer(SymbolLayer("heatmark-places-labels", PLACES_SOURCE).withProperties(
        iconImage(get("labelImage")), iconAnchor("bottom"), iconOffset(arrayOf(0f, -14f)),
      ))
      style.addLayer(CircleLayer("heatmark-position-halo", POSITION_SOURCE).withProperties(
        circleColor(get("color")), circleOpacity(0.10f), circleRadius(24f),
        circleStrokeWidth(1f), circleStrokeColor(get("color")), circleStrokeOpacity(.6f),
      ))
      style.addLayer(CircleLayer("heatmark-position-dot", POSITION_SOURCE).withProperties(
        circleColor(get("color")), circleRadius(6f), circleStrokeWidth(2f), circleStrokeColor("#EEF0F4"),
      ))
      for (dark in listOf(false, true)) {
        val pattern = createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        Canvas(pattern).apply {
          // The canvas is a solid layer, not embedded into a native pattern atlas.
          // Transparent patterns keep theme switches from retaining an opaque old canvas.
          drawCircle(4f, 4f, 0.9f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor(if (dark) "#343E48" else "#C3CED0")
          })
        }
        style.addImage(if (dark) "heatmark-stipple-dark" else "heatmark-stipple-light", pattern)
      }
      style.addLayerAbove(BackgroundLayer("heatmark-geography-stipple"), "background")
      applyAppearance(style)
      error = null
      loaded = true
      render()
    }
  }

  private fun applyAppearance(style: Style) {
    val canvas = if (darkTheme) "#09090B" else "#F1F5F4"
    val label = if (darkTheme) "#94A3B8" else "#52656F"
    map?.uiSettings?.setAttributionTintColor(android.graphics.Color.parseColor(label))
    // Keep the provider's real geometry and all data sources; only paint changes.
    style.layers.filterIsInstance<FillLayer>().filterNot { it.id.startsWith("heatmark-") }.forEach {
      it.setProperties(fillColor(if (it.id.startsWith("water")) {
        if (darkTheme) "#101C24" else "#DDEBF1"
      } else if (darkTheme) "#151C20" else "#E8EEEB"))
    }
    style.layers.filterIsInstance<LineLayer>().filterNot { it.id.startsWith("heatmark-") }.forEach {
      // Provider roads include highway/railway/tunnel IDs, not just "road".
      val color = when (it.sourceLayer) {
        "transportation", "aeroway" -> if (darkTheme) "#3D4850" else
          if (it.id.contains("casing")) "#D7E1E5" else "#FFFFFF"
        "waterway" -> if (darkTheme) "#243642" else "#BFD4DC"
        else -> if (darkTheme) "#37424A" else "#B8C8D0"
      }
      it.setProperties(lineColor(color), lineOpacity(.65f))
    }
    style.layers.filterIsInstance<SymbolLayer>().filterNot { it.id.startsWith("heatmark-") }.forEach {
      it.setProperties(textColor(label), textHaloColor(canvas), textHaloWidth(1f))
    }
    (style.getLayer(HEAT_LAYER) as? CircleLayer)?.setProperties(circleStrokeColor(canvas))
    (style.getLayer("heatmark-movement-dots") as? CircleLayer)?.setProperties(
      circleColor(if (darkTheme) "#7EAEF7" else "#1766CC"), circleStrokeColor(canvas))
    (style.getLayer("heatmark-places-points") as? CircleLayer)?.setProperties(
      circleStrokeColor(canvas))
    applyTexture()
  }

  private fun applyTexture() {
    style?.layers?.filterIsInstance<FillLayer>()?.filter {
      it.id.startsWith("landuse") || it.id == "building"
    }?.forEach { it.setProperties(PropertyValue<String>("fill-pattern", if (showTexture) stippleImageId else null)) }
    (style?.getLayer("background") as? BackgroundLayer)?.setProperties(
      backgroundColor(if (darkTheme) "#09090B" else "#F1F5F4"), PropertyValue<String>("background-pattern", null))
    (style?.getLayer("heatmark-geography-stipple") as? BackgroundLayer)?.setProperties(
      backgroundPattern(stippleImageId), visibility(if (showTexture) "visible" else "none"))
  }

  fun setPlaceContext(places: List<ResolvedPlace>, current: ResolvedPlace?) {
    resolvedPlaces = places
    currentPlace = current
    render()
  }

  fun update(cells: List<HeatCell>, location: LiveLocation?, fresh: Boolean,
    places: List<NamedPlaceEntity> = emptyList(), trail: List<LocationSampleEntity> = emptyList()) {
    this.cells = cells
    this.location = location
    this.fresh = fresh
    this.places = places
    this.trail = trail
    if (!initialPositionSet && location != null && map != null) {
      initialPositionSet = true
      map?.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(location.latitude, location.longitude), 14.0))
    }
    render()
  }

  private fun render() {
    updateScreenPosition()
    if (style == null) return
    val projection = map?.projection
    val bounds = projection?.visibleRegion?.latLngBounds
    fun visible(lat: Double, lng: Double) = bounds?.contains(LatLng(lat, lng)) != false
    val visibleCells = if (showHeat) cells.asSequence().filter { visible(it.cell.lat, it.cell.lng) }.take(1000).toList() else emptyList()
    renderedCells = visibleCells
    val areas = visibleCells.map { cell ->
      val ring = geographicAccuracyRing(LiveLocation(cell.cell.lat, cell.cell.lng,
        DWELL_AREA_RADIUS_METERS.toFloat(), 0))
      Feature.fromGeometry(Polygon.fromLngLats(listOf(ring.map { (lng, lat) -> Point.fromLngLat(lng, lat) }))).apply {
        addNumberProperty("lat", cell.cell.lat); addNumberProperty("lng", cell.cell.lng)
        addStringProperty("color", dwellDotAppearance(cell.durationMs, 100f).colorHex)
      }
    }
    style?.getSourceAs<GeoJsonSource>(HEAT_AREA_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(areas))
    val features = visibleCells.flatMap { cell ->
      val here = projection?.toScreenLocation(LatLng(cell.cell.lat, cell.cell.lng))
      val neighborCoordinate = geographicOffset(cell.cell.lat, cell.cell.lng, DWELL_AREA_RADIUS_METERS / 4, 0.0)
      val neighbor = projection?.toScreenLocation(LatLng(neighborCoordinate.second, neighborCoordinate.first))
      val spacing = if (here != null && neighbor != null) hypot(neighbor.x - here.x, neighbor.y - here.y) / pixelRatio else 12f
      val appearance = dwellDotAppearance(cell.durationMs, spacing)
      val centerBand = DwellSpectrum.indexOf(appearance.colorHex)
      dwellFootprint(cell).map { dot ->
        Feature.fromGeometry(Point.fromLngLat(dot.longitude, dot.latitude)).apply {
          addNumberProperty("lat", cell.cell.lat); addNumberProperty("lng", cell.cell.lng)
          addNumberProperty("duration", cell.durationMs)
          addNumberProperty("radius", (appearance.radius * (1 - .5 * dot.radialFraction)).coerceAtMost((spacing * .42).coerceAtLeast(.15)))
          // Radial falloff encodes one area symbol; it is not per-dot dwell data.
          addStringProperty("color", DwellSpectrum[(centerBand * (1 - dot.radialFraction * .9)).toInt()])
        }
      }
    }
    style?.getSourceAs<GeoJsonSource>(HEAT_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(features))
    val pathDots = if (showTrails) trail.asSequence().filter { visible(it.latitude, it.longitude) }
      .takeLastVisible(10_000).map { Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)) }.toList() else emptyList()
    style?.getSourceAs<GeoJsonSource>(TRAIL_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(pathDots))
    val position = location?.let {
      Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)).apply {
        addStringProperty("color", if (fresh) "#3B82F6" else "#64748B")
      }
    }
    style?.getSourceAs<GeoJsonSource>(POSITION_SOURCE)?.setGeoJson(
      FeatureCollection.fromFeatures(listOfNotNull(position)))
    val ring = location?.takeIf { fresh }?.let(::geographicAccuracyRing).orEmpty()
    val accuracy = if (ring.isEmpty()) emptyList() else listOf(Feature.fromGeometry(
      Polygon.fromLngLats(listOf(ring.map { (lng, lat) -> Point.fromLngLat(lng, lat) }))))
    style?.getSourceAs<GeoJsonSource>(ACCURACY_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(accuracy))
    val activeImages = mutableSetOf<String>()
    val currentPlaceId = if (fresh) currentPlace?.id else null
    val visiblePlaces = places.filter { place ->
      visible(place.latitude, place.longitude) || resolvedPlaces.find { it.id == place.id }?.boundary?.let { boundary ->
        boundary.contains(com.example.yourheatmaps.data.GeoPoint(cameraLatitude,cameraLongitude)) ||
          boundary.vertices.any { visible(it.latitude,it.longitude) }
      } == true || distanceMeters(cameraLatitude, cameraLongitude,
        place.latitude, place.longitude) <= place.radiusMeters || geographicAccuracyRing(LiveLocation(place.latitude, place.longitude,
        place.radiusMeters.toFloat(), 0)).any { (lng,lat) -> visible(lat,lng) }
    }.take(1000)
    fun placeColor(place: NamedPlaceEntity) = if (place.id == selectedPlaceId || place.id == currentPlaceId)
      if (darkTheme) "#78ACFF" else "#1766CC" else if (darkTheme) "#6DBFA5" else "#267661"
    val boundaries = visiblePlaces.map { place ->
      val ring = geographicAccuracyRing(LiveLocation(place.latitude, place.longitude, place.radiusMeters.toFloat(), 0))
      val realBoundary=resolvedPlaces.find { it.id == place.id }?.boundaryJson
      (realBoundary?.let { Feature.fromJson("{\"type\":\"Feature\",\"geometry\":$it,\"properties\":{}}") }
        ?: Feature.fromGeometry(Polygon.fromLngLats(listOf(ring.map { (lng,lat) -> Point.fromLngLat(lng,lat) })))).apply {
        addNumberProperty("placeId", place.id); addStringProperty("color", placeColor(place))
        addNumberProperty("radiusMeters", place.radiusMeters)
        addNumberProperty("width", if (place.id == selectedPlaceId || place.id == currentPlaceId) 2.5f else 1.5f)
      }
    }
    val mappedCurrent = currentPlace?.takeIf { it.source=="osm" && fresh }?.boundaryJson?.let {
      Feature.fromJson("{\"type\":\"Feature\",\"geometry\":$it,\"properties\":{}}").apply {
        addStringProperty("color",if(darkTheme) "#78ACFF" else "#1766CC"); addNumberProperty("width",2.5f)
      }
    }
    style?.getSourceAs<GeoJsonSource>(PLACES_AREA_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(boundaries+listOfNotNull(mappedCurrent)))
    val placeFeatures = visiblePlaces.map { place ->
      val color = placeColor(place)
      val mapped = resolvedPlaces.find { it.id == place.id }?.boundaryJson != null
      val id = "heatmark-place-${place.id}-${darkTheme}-${place.name}-${place.radiusMeters}-$color${if(mapped) "-building" else ""}"
      activeImages.add(id)
      if (placeImages.add(id)) style?.addImage(id, placeLabel(place.name, place.radiusMeters, color, mapped))
      Feature.fromGeometry(Point.fromLngLat(place.longitude, place.latitude)).apply {
        addStringProperty("name", place.name); addStringProperty("labelImage", id)
        addNumberProperty("placeId", place.id); addStringProperty("color", color)
      }
    }
    style?.getSourceAs<GeoJsonSource>(PLACES_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(placeFeatures))
    (placeImages - activeImages).forEach { style?.removeImage(it); placeImages.remove(it) }
  }

  /** Personal labels use device fonts, including Unicode, with no glyph-server dependency. */
  private fun placeLabel(name: String, radiusMeters: Double, accent: String, mapped: Boolean = false): Bitmap {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      textSize = 13f * pixelRatio
      typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
    }
    val padding = 12f * pixelRatio
    val displayName = android.text.TextUtils.ellipsize(name, android.text.TextPaint(paint), 180f*pixelRatio,
      android.text.TextUtils.TruncateAt.END).toString()
    val metrics = paint.fontMetrics
    val detail = if(mapped) "Mapped building" else "Saved area · ${radiusMeters.toInt()}m"
    val width = maxOf(paint.measureText(displayName), paint.measureText(detail) * 10f/13f) + padding*2
    val bitmap = createBitmap(width.toInt().coerceAtLeast(1), (50f*pixelRatio).toInt().coerceAtLeast(1))
    bitmap.density = (160 * pixelRatio).toInt()
    val canvas = Canvas(bitmap)
    paint.color = android.graphics.Color.parseColor(if (darkTheme) "#222D35" else "#FFFFFF")
    canvas.drawRoundRect(0f,0f,bitmap.width.toFloat(),bitmap.height.toFloat(),12f*pixelRatio,12f*pixelRatio,paint)
    paint.style = Paint.Style.STROKE; paint.strokeWidth = pixelRatio
    paint.color = android.graphics.Color.parseColor(accent)
    canvas.drawRoundRect(pixelRatio,pixelRatio,bitmap.width-pixelRatio,bitmap.height-pixelRatio,12f*pixelRatio,12f*pixelRatio,paint)
    paint.style = Paint.Style.FILL
    paint.color = android.graphics.Color.parseColor(if (darkTheme) "#EEF0F4" else "#1D2B32")
    canvas.drawText(displayName, padding, 7f*pixelRatio - metrics.ascent, paint)
    paint.textSize = 10f*pixelRatio
    paint.typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
    paint.color = android.graphics.Color.parseColor(if (darkTheme) "#C0CAD0" else "#52656F")
    canvas.drawText(detail, padding, 38f*pixelRatio, paint)
    return bitmap
  }

  private fun updateScreenPosition() {
    locationScreenPoint = location?.let { location ->
      map?.projection?.toScreenLocation(LatLng(location.latitude, location.longitude))
        ?.let { Offset(it.x, it.y) }
    }
  }
}

// Most recent visible actual fixes, with bounded renderer memory.
private fun <T> Sequence<T>.takeLastVisible(limit: Int): List<T> {
  val buffer = ArrayDeque<T>()
  forEach { if (buffer.size == limit) buffer.removeFirst(); buffer.addLast(it) }
  return buffer.toList()
}

@Composable
fun HeatmarkMap(controller: HeatmarkMapController, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val darkTheme = isSystemInDarkTheme()
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  var saved by rememberSaveable { mutableStateOf<Bundle?>(null) }
  val view = remember {
    MapLibre.getInstance(context)
    MapNetwork.configure()
    controller.setDarkTheme(darkTheme)
    MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)
      .localIdeographFontFamilyEnabled(true).localIdeographFontFamily("sans-serif").foregroundLoadColor(
      if (darkTheme) 0xFF09090B.toInt() else 0xFFF1F5F4.toInt())
      .camera(controller.lastCameraPosition ?: CameraPosition.Builder().target(LatLng(0.0, 0.0)).zoom(1.6).build())).apply {
      if (Build.VERSION.SDK_INT >= 29) isForceDarkAllowed = false
      onCreate(saved)
      addOnDidFailLoadingMapListener { controller.error = "Map couldn't load. Check your connection and retry." }
      getMapAsync { if (!isDestroyed) controller.attach(it, saved != null || controller.lastCameraPosition != null, resources.displayMetrics.density) }
    }
  }
  DisposableEffect(view, lifecycle) {
    var started = false
    var resumed = false
    fun sync() {
      val start = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
      val resume = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
      if (resumed && !resume) { view.onPause(); resumed = false }
      if (started && !start) {
        saved = Bundle().apply { view.onSaveInstanceState(this) }
        view.onStop(); started = false
      }
      if (!started && start) { view.onStart(); started = true }
      if (!resumed && resume) { view.onResume(); resumed = true }
    }
    val observer = LifecycleEventObserver { _, _ -> sync() }
    lifecycle.addObserver(observer)
    sync()
    onDispose {
      controller.rememberCamera()
      lifecycle.removeObserver(observer)
      saved = Bundle().apply { view.onSaveInstanceState(this) }
      if (resumed) view.onPause()
      if (started) view.onStop()
      view.onDestroy()
      controller.map = null
      controller.style = null
      controller.loaded = false
    }
  }
  AndroidView(factory = { view }, modifier = modifier)
}
