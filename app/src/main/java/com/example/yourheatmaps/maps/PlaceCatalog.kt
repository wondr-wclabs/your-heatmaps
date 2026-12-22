package com.example.yourheatmaps.maps

import com.example.yourheatmaps.data.*
import com.example.yourheatmaps.data.db.*
import com.google.gson.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

const val PUBLIC_PLACE_ENDPOINT = "https://overpass-api.de/api/interpreter"
const val MAX_PLACE_DOWNLOAD_BYTES = 8 * 1024 * 1024
data class PlaceDownloadState(val busy: Boolean=false, val error: String?=null, val result: String?=null)

/** Explicit local-area requests only. Public Overpass is not used as an always-on app backend. */
class PlaceCatalogRepository(private val dao: ContextDao, scope: CoroutineScope) {
  val status=MutableStateFlow(PlaceDownloadState())
  private val downloads=Mutex()
  private var lastRequestAt=0L
  fun observeCoverage()=dao.observeCoverage()
  val catalog=dao.observePlaces().map { rows -> withContext(Dispatchers.Default) { rows.map(::decodeCatalogPlace) } }
    .catch { status.value=PlaceDownloadState(error="Downloaded place data couldn't be read."); emit(emptyList()) }
    .stateIn(scope,SharingStarted.Eagerly,null)
  suspend fun resolver(): PlaceResolver {
    return PlaceResolver(catalog.filterNotNull().first())
  }
  suspend fun download(name: String, latitude: Double, longitude: Double, radiusKm: Int) = downloads.withLock {
    status.value=PlaceDownloadState(busy=true)
    try {
      require(name.isNotBlank() && name.length<=60) { "Give this area a short name." }
      require(radiusKm in listOf(1,5)) { "Choose 1 or 5 km for place data." }
      check(dao.coverageCount()<10) { "Remove downloaded place data before adding more than 10 areas." }
      check(System.currentTimeMillis()-lastRequestAt>=60_000) { "Wait one minute before another place-data request." }
      val bounds=offlineBounds(latitude,longitude,radiusKm)
      val query=placeQuery(bounds,latitude,longitude)
      lastRequestAt=System.currentTimeMillis()
      val response=withContext(Dispatchers.IO) { requestPlaceData(query) }
      val now=System.currentTimeMillis()
      val places=withContext(Dispatchers.Default) { parsePlaceData(response,now) }
      // Both writes form one transaction through the DAO; no half-ready download marker.
      dao.installPlaces(places,PlaceCoverageEntity(name=name,south=bounds.south,west=bounds.west,
        north=bounds.north,east=bounds.east,downloadedAt=now))
      status.value=PlaceDownloadState(result="${places.count { it.name.isNotBlank() && it.kind!="road" }} mapped names downloaded. Available offline.")
    } catch(cancelled: CancellationException) { status.value=PlaceDownloadState(); throw cancelled }
      catch(failure: Exception) { status.value=PlaceDownloadState(error=failure.message ?: "Place data couldn't download. Existing data is unchanged.") }
  }
  suspend fun clear() = downloads.withLock {
    try { dao.removeCatalog(); status.value=PlaceDownloadState() }
    catch(cancelled: CancellationException) { throw cancelled }
    catch(_: Exception) { status.value=PlaceDownloadState(error="Couldn't remove place downloads. Existing data is retained.") }
  }
}

fun placeQuery(bounds: OfflineBounds, latitude: Double, longitude: Double): String {
  require(validCoordinates(latitude,longitude))
  val box=String.format(Locale.US,"%.6f,%.6f,%.6f,%.6f",bounds.south,bounds.west,bounds.north,bounds.east)
  val center=String.format(Locale.US,"%.6f,%.6f",latitude,longitude)
  return """[out:json][timeout:25][maxsize:33554432];
    is_in($center)->.containers;
    (
      nwr[~"^(amenity|leisure|landuse|place|tourism|shop|office|building)$"~"."][name]($box);
      way[building]($box);
      way[highway]($box);
      way(pivot.containers)[name][amenity~"^(university|college|school)$"];
      rel(pivot.containers)[name][amenity~"^(university|college|school)$"];
    );out geom 10001;""".trimIndent()
}

private fun requestPlaceData(query: String): String {
  val connection=URL(PUBLIC_PLACE_ENDPOINT).openConnection() as HttpURLConnection
  try {
    connection.requestMethod="POST"; connection.doOutput=true
    connection.connectTimeout=15_000; connection.readTimeout=40_000
    connection.instanceFollowRedirects=false
    connection.setRequestProperty("User-Agent","Heatmark/1.0 (explicit local-area OSM download)")
    connection.setRequestProperty("Content-Type","text/plain; charset=utf-8")
    connection.setRequestProperty("Accept-Encoding","gzip")
    connection.outputStream.use { it.write(query.toByteArray(Charsets.UTF_8)) }
    check(connection.responseCode==200) { when(connection.responseCode) {
      429 -> "Place provider is busy. Try again later; existing offline data is retained."
      else -> "Place provider returned HTTP ${connection.responseCode}. Try later or choose a smaller area."
    } }
    val input=connection.inputStream.let { if(connection.contentEncoding=="gzip") java.util.zip.GZIPInputStream(it) else it }
    return input.use {
      val output=java.io.ByteArrayOutputStream()
      val buffer=ByteArray(8192)
      while(true) {
        val count=it.read(buffer); if(count<0) break
        check(output.size()+count<=MAX_PLACE_DOWNLOAD_BYTES) { "Place data exceeds 8 MB. Choose a smaller area." }
        output.write(buffer,0,count)
      }
      val bytes=output.toByteArray()
      check(bytes.size<=MAX_PLACE_DOWNLOAD_BYTES) { "Place data exceeds 8 MB. Choose a smaller area." }
      bytes.toString(Charsets.UTF_8)
    }
  } finally { connection.disconnect() }
}

private fun coordinates(points: List<GeoPoint>)=JsonArray().apply { points.forEach { p ->
  add(JsonArray().apply { add(p.longitude); add(p.latitude) })
} }
private fun geometry(type: String, coordinates: JsonArray) = JsonObject().apply {
  addProperty("type",type); add("coordinates",coordinates)
}.toString()
private fun points(array: JsonArray?): List<GeoPoint>? = runCatching {
  require(array!=null && array.size() in 1..20_000)
  array.map { p -> p.asJsonObject.let { GeoPoint(it["lat"].asDouble,it["lon"].asDouble) }
    .also { require(validCoordinates(it.latitude,it.longitude)) } }
}.getOrNull()

/** Join relation ways only when every part closes exactly; never draw a made-up connector. */
internal fun stitchRings(parts: List<List<GeoPoint>>): List<List<GeoPoint>>? {
  val remaining=parts.toMutableList(); val rings=mutableListOf<List<GeoPoint>>()
  while(remaining.isNotEmpty()) {
    val ring=remaining.removeAt(0).toMutableList()
    if(ring.size<2) return null
    while(ring.first()!=ring.last()) {
      val index=remaining.indexOfFirst { it.firstOrNull()==ring.last() || it.lastOrNull()==ring.last() }
      if(index<0) return null
      val part=remaining.removeAt(index).let { if(it.first()==ring.last()) it else it.reversed() }
      ring.addAll(part.drop(1)); if(ring.size>20_000) return null
    }
    if(ring.size<4) return null
    rings.add(ring)
  }
  return rings
}

fun parsePlaceData(text: String, downloadedAt: Long): List<MapPlaceEntity> {
  require(text.toByteArray().size<=MAX_PLACE_DOWNLOAD_BYTES)
  val root=JsonParser.parseString(text).asJsonObject
  check(!root.has("remark")) { "Place provider returned incomplete data. Try a smaller area." }
  val elements=root.getAsJsonArray("elements") ?: error("Provider returned no place-data array.")
  check(elements.size()<=10_000) { "More than 10,000 map features. Choose a smaller area." }
  val result=elements.mapNotNull { value -> runCatching {
    val element=value.asJsonObject; val tags=element.getAsJsonObject("tags") ?: return@runCatching null
    fun tag(key: String)=tags[key]?.asString.orEmpty()
    val name=tag("name").trim().take(200)
    val kind=when {
      tag("highway").isNotBlank() -> "road"
      tag("amenity") in listOf("university","college","school") || tag("landuse").isNotBlank() ||
        tag("place") in listOf("suburb","neighbourhood","quarter","campus") -> "area"
      tag("building").isNotBlank() -> "building"
      else -> "venue"
    }
    val type=element["type"].asString
    val id=element["id"].asLong
    require(id>0 && id<Long.MAX_VALUE/3-3)
    val localId=-(id*3+when(type) { "node"->1; "way"->2; "relation"->3; else->error("Unsupported OSM type") })
    val json=when(type) {
      "node" -> {
        require(name.isNotBlank()); val point=GeoPoint(element["lat"].asDouble,element["lon"].asDouble)
        require(validCoordinates(point.latitude,point.longitude))
        geometry("Point",coordinates(listOf(point))[0].asJsonArray)
      }
      "way" -> {
        val points=points(element.getAsJsonArray("geometry")) ?: return@runCatching null
        if(kind=="road") geometry("LineString",coordinates(points))
        else { require(points.size>=4 && points.first()==points.last()); geometry("Polygon",JsonArray().apply { add(coordinates(points)) }) }
      }
      "relation" -> {
        require(tag("type") in listOf("multipolygon","boundary"))
        val members=element.getAsJsonArray("members") ?: return@runCatching null
        val ways=members.filter { it.asJsonObject["type"].asString=="way" }.map { it.asJsonObject }
        require(ways.size in 1..300)
        require(ways.all { it["role"]?.asString in listOf("outer","inner","") && points(it.getAsJsonArray("geometry"))!=null })
        val outer=stitchRings(ways.filter { it["role"]?.asString!="inner" }.map { points(it.getAsJsonArray("geometry"))!! }) ?: return@runCatching null
        val inner=stitchRings(ways.filter { it["role"]?.asString=="inner" }.map { points(it.getAsJsonArray("geometry"))!! }) ?: return@runCatching null
        val polygons=outer.map { ring -> listOf(ring)+inner.filter { hole -> PlaceBoundary.Polygon(listOf(listOf(ring))).contains(hole.first()) } }
        require(polygons.sumOf { it.size-1 }==inner.size)
        geometry("MultiPolygon",JsonArray().apply { polygons.forEach { rings -> add(JsonArray().apply { rings.forEach { add(coordinates(it)) } }) } })
      }
      else -> return@runCatching null
    }
    if(kind!="road" && type!="node") require(decodeBoundary(json)!=null)
    MapPlaceEntity(localId,name,kind,json,downloadedAt)
  }.getOrNull() }.toMutableList()
  // A single named OSM point in an otherwise unnamed building supplies a genuine map name.
  val decoded=result.map(::decodeCatalogPlace)
  val pois=decoded.filter { it.point!=null && it.entity.name.isNotBlank() }
  result.indices.forEach { index ->
    val building=decoded[index]
    if(building.entity.kind=="building" && building.entity.name.isBlank() && building.boundary!=null) {
      val within=pois.filter { building.boundary.contains(it.point!!) }
      if(within.size==1) result[index]=building.entity.copy(name=within.single().entity.name)
    }
  }
  check(result.sumOf { it.geometryJson.length }<=MAX_PLACE_DOWNLOAD_BYTES) { "Map geometry exceeds the local-area limit." }
  return result.distinctBy { it.id }
}
