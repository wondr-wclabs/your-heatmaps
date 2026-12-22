package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.*
import com.google.gson.JsonParser
import kotlin.math.*

data class GeoPoint(val latitude: Double, val longitude: Double)

/** Local small-area geometry: holes are excluded, unclosed rings and missing geometry are rejected. */
sealed interface PlaceBoundary {
  val area: Double
  val center: GeoPoint
  val vertices: List<GeoPoint>
  fun contains(point: GeoPoint): Boolean
  fun distanceToEdge(point: GeoPoint): Double
  fun supports(fix: LiveLocation) = fix.accuracyMeters.isFinite() && fix.accuracyMeters in 0f..50f &&
    contains(GeoPoint(fix.latitude,fix.longitude)) && distanceToEdge(GeoPoint(fix.latitude,fix.longitude)) >= fix.accuracyMeters
  fun clearlyOutside(fix: LiveLocation) = fix.accuracyMeters.isFinite() && fix.accuracyMeters in 0f..50f &&
    !contains(GeoPoint(fix.latitude,fix.longitude)) && distanceToEdge(GeoPoint(fix.latitude,fix.longitude)) > fix.accuracyMeters + 5
  fun encloses(other: PlaceBoundary): Boolean {
    if (area <= other.area * 1.01) return false
    if (other is Circle) return contains(other.center) && distanceToEdge(other.center) > other.radius
    if (!other.vertices.all(::contains)) return false
    if (this is Circle) return true // a circle is convex
    // Reject concave boundary crossings and holes enclosed by the child, not just its vertices.
    this as Polygon
    other as Polygon
    val ownEdges = polygons.flatMap { it }.flatMap { it.zipWithNext() }
    val childEdges = other.polygons.flatMap { it }.flatMap { it.zipWithNext() }
    if (childEdges.any { (a,b) -> ownEdges.any { (c,d) -> segmentsIntersect(a,b,c,d) } }) return false
    return polygons.flatMap { it.drop(1) }.none { hole -> hole.any(other::contains) }
  }

  data class Circle(override val center: GeoPoint, val radius: Double): PlaceBoundary {
    override val area = PI*radius*radius
    override val vertices get() = geographicAccuracyRing(LiveLocation(center.latitude,center.longitude,radius.toFloat(),0),16)
      .map { GeoPoint(it.second,it.first) }
    override fun contains(point: GeoPoint) = distanceMeters(center.latitude,center.longitude,point.latitude,point.longitude) <= radius
    override fun distanceToEdge(point: GeoPoint) = abs(radius-distanceMeters(center.latitude,center.longitude,point.latitude,point.longitude))
  }
  data class Polygon(val polygons: List<List<List<GeoPoint>>>): PlaceBoundary {
    override val vertices = polygons.flatMap { it.first() }
    private val bounds = polygons.map { rings -> rings.first().let { ring ->
      doubleArrayOf(ring.minOf { it.latitude },ring.maxOf { it.latitude },ring.minOf { it.longitude },ring.maxOf { it.longitude })
    } }
    override val center = vertices.first() // a point on the real polygon, not an invented venue center
    override val area = polygons.sumOf { rings -> ringArea(rings.first()) - rings.drop(1).sumOf(::ringArea) }.coerceAtLeast(1.0)
    override fun contains(point: GeoPoint) = polygons.indices.any { index ->
      val box=bounds[index]; val rings=polygons[index]
      point.latitude in box[0]..box[1] && (box[3]-box[2]>180 || point.longitude in box[2]..box[3]) &&
        inRing(point,rings.first()) && rings.drop(1).none { inRing(point,it) }
    }
    override fun distanceToEdge(point: GeoPoint) = polygons.flatMap { it }.minOf { ring ->
      ring.zipWithNext().minOf { (a,b) -> segmentDistance(point,a,b) }
    }
  }
}

private fun xy(p: GeoPoint, origin: GeoPoint): Pair<Double,Double> =
  Math.toRadians(((p.longitude-origin.longitude+540)%360)-180)*6_371_000*cos(Math.toRadians(origin.latitude)) to
    Math.toRadians(p.latitude-origin.latitude)*6_371_000

private fun segmentsIntersect(a: GeoPoint, b: GeoPoint, c: GeoPoint, d: GeoPoint): Boolean {
  val (bx,by)=xy(b,a); val (cx,cy)=xy(c,a); val (dx,dy)=xy(d,a)
  val first=bx*cy-by*cx; val second=bx*dy-by*dx
  val third=(dx-cx)*(-cy)-(dy-cy)*(-cx)
  val fourth=(dx-cx)*(by-cy)-(dy-cy)*(bx-cx)
  return first*second <= 0 && third*fourth <= 0 &&
    maxOf(minOf(0.0,bx),minOf(cx,dx)) <= minOf(maxOf(0.0,bx),maxOf(cx,dx)) &&
    maxOf(minOf(0.0,by),minOf(cy,dy)) <= minOf(maxOf(0.0,by),maxOf(cy,dy))
}

internal fun segmentDistance(p: GeoPoint, a: GeoPoint, b: GeoPoint): Double {
  val (ax,ay)=xy(a,p); val (bx,by)=xy(b,p)
  val dx=bx-ax; val dy=by-ay
  val fraction = if (dx*dx+dy*dy == 0.0) 0.0 else (-(ax*dx+ay*dy)/(dx*dx+dy*dy)).coerceIn(0.0,1.0)
  return hypot(ax+fraction*dx,ay+fraction*dy)
}
private fun inRing(p: GeoPoint, ring: List<GeoPoint>): Boolean {
  var inside=false
  ring.zipWithNext().forEach { (a,b) ->
    val (ax,ay)=xy(a,p); val (bx,by)=xy(b,p)
    if ((ay>0)!=(by>0) && 0 < (bx-ax)*(-ay)/(by-ay)+ax) inside=!inside
  }
  return inside
}
private fun ringArea(ring: List<GeoPoint>): Double {
  val origin=ring.first()
  return abs(ring.zipWithNext().sumOf { (a,b) -> val (ax,ay)=xy(a,origin); val (bx,by)=xy(b,origin); ax*by-bx*ay })/2
}

fun decodeBoundary(json: String): PlaceBoundary.Polygon? = runCatching {
  val objectValue=JsonParser.parseString(json).asJsonObject
  val coordinates=objectValue.getAsJsonArray("coordinates")
  val polygonArrays=if(objectValue["type"].asString=="Polygon") listOf(coordinates) else {
    require(objectValue["type"].asString=="MultiPolygon"); coordinates.map { it.asJsonArray }
  }
  require(polygonArrays.size in 1..200)
  val polygons=polygonArrays.map { polygon -> polygon.map { ring -> ring.asJsonArray.map { pair ->
    val values=pair.asJsonArray; GeoPoint(values[1].asDouble,values[0].asDouble).also {
      require(validCoordinates(it.latitude,it.longitude))
    }
  }.also { require(it.size in 4..20_000 && it.first()==it.last() && ringArea(it)>1) } }.also { require(it.isNotEmpty()) } }
  require(polygons.sumOf { rings -> rings.sumOf { it.size } } <= 30_000)
  PlaceBoundary.Polygon(polygons)
}.getOrNull()

data class CatalogPlace(val entity: MapPlaceEntity, val boundary: PlaceBoundary.Polygon? = decodeBoundary(entity.geometryJson),
  val point: GeoPoint? = null, val line: List<GeoPoint> = emptyList())

fun decodeCatalogPlace(entity: MapPlaceEntity): CatalogPlace = runCatching {
  val json=JsonParser.parseString(entity.geometryJson).asJsonObject
  when(json["type"].asString) {
    "Point" -> json.getAsJsonArray("coordinates").let { CatalogPlace(entity,point=GeoPoint(it[1].asDouble,it[0].asDouble).also { p -> require(validCoordinates(p.latitude,p.longitude)) }) }
    "LineString" -> CatalogPlace(entity,line=json.getAsJsonArray("coordinates").map { p -> p.asJsonArray.let { GeoPoint(it[1].asDouble,it[0].asDouble).also { v -> require(validCoordinates(v.latitude,v.longitude)) } } }.also { require(it.size>=2) })
    else -> CatalogPlace(entity)
  }
}.getOrElse { CatalogPlace(entity,boundary=null) }

data class ResolvedPlace(val id: Long, val name: String, val boundary: PlaceBoundary, val contextPath: String = "",
  val source: String = "saved", val isVenue: Boolean = true, val boundaryJson: String? = null) {
  val label get() = listOf(name,contextPath).filter { it.isNotBlank() }.joinToString(" · ")
  fun notificationPlace() = NamedPlaceEntity(id,name,boundary.center.latitude,boundary.center.longitude,
    (boundary as? PlaceBoundary.Circle)?.radius ?: 0.0)
}
data class CurrentPlaceContext(val place: ResolvedPlace? = null, val supported: Boolean = false,
  val checkingBoundary: Boolean = false, val observedAt: Long = 0, val sinceMs: Long = 0,
  val durationMs: Long = 0, val nearbyName: String? = null, val supportedAt: Long = 0) {
  fun label(now: Long, active: Boolean): String = when {
    place != null && (!active || now-supportedAt !in 0..PLACE_FIX_GAP_MS) -> "Last at ${place.label}"
    place != null -> "At ${place.label}"
    nearbyName != null && active && now-observedAt in 0..PLACE_FIX_GAP_MS -> "Near $nearbyName"
    else -> "Place not identified"
  }
}

class PlaceResolver(val catalog: List<CatalogPlace>) {
  private var cachedSaved: List<NamedPlaceEntity>? = null
  private var cachedCandidates = emptyList<ResolvedPlace>()
  fun candidates(saved: List<NamedPlaceEntity>): List<ResolvedPlace> {
    if(cachedSaved==saved) return cachedCandidates
    val buildings=catalog.filter { it.entity.kind=="building" && it.boundary!=null }
    val user=saved.map { place ->
      val origin=GeoPoint(place.latitude,place.longitude)
      val building=if(place.useMappedBuilding && place.placeType=="place") buildings.filter { it.boundary!!.contains(origin) }.minByOrNull { it.boundary!!.area } else null
      ResolvedPlace(place.id,place.name,building?.boundary ?: PlaceBoundary.Circle(origin,place.radiusMeters),
        source=if(building==null) "saved" else "saved_mapped_building",isVenue=place.placeType!="area",
        boundaryJson=building?.entity?.geometryJson)
    }
    val mapped=catalog.filter { it.boundary!=null && it.entity.name.isNotBlank() && it.entity.kind!="road" }.map { feature ->
      ResolvedPlace(feature.entity.id,feature.entity.name,feature.boundary!!,source="osm",
        isVenue=feature.entity.kind!="area",boundaryJson=feature.entity.geometryJson)
    }
    // A user name owns the same mapped building; never compete against its OSM alias.
    cachedSaved=saved.toList()
    cachedCandidates=user+mapped.filter { mappedPlace -> user.none { it.boundaryJson!=null && it.boundaryJson==mappedPlace.boundaryJson } }
    return cachedCandidates
  }
  fun resolve(fix: LiveLocation, saved: List<NamedPlaceEntity>): ResolvedPlace? {
    if (!validCoordinates(fix.latitude,fix.longitude)) return null
    val all=candidates(saved)
    val inside=all.filter { it.boundary.supports(fix) }
    val users=inside.filter { it.source.startsWith("saved") }
    val options=if(users.any { it.isVenue }) users.filter { it.isVenue } else inside
    val chosen=options.sortedBy { it.boundary.area }.firstOrNull { candidate ->
      options.all { other -> other.id==candidate.id || other.boundary.encloses(candidate.boundary) }
    } ?: return null
    val parents=inside.filter { it.id!=chosen.id && !it.isVenue && it.boundary.encloses(chosen.boundary) }
      .sortedBy { it.boundary.area }.map { it.name }.distinct().filter { it!=chosen.name }
    return chosen.copy(contextPath=parents.joinToString(" · "))
  }
  fun nearby(fix: LiveLocation): String? = if (!fix.accuracyMeters.isFinite() || fix.accuracyMeters !in 0f..50f) null else catalog.filter { it.point!=null && it.entity.name.isNotBlank() }
    .map { it to distanceMeters(fix.latitude,fix.longitude,it.point!!.latitude,it.point.longitude) }
    .filter { it.second<=100 }.sortedBy { it.second }.firstOrNull()?.first?.entity?.name
  fun roadAt(a: LiveLocation, b: LiveLocation): String? {
    fun near(fix: LiveLocation, road: CatalogPlace) = road.line.zipWithNext().any { (x,y) ->
      segmentDistance(GeoPoint(fix.latitude,fix.longitude),x,y) <= minOf(20.0,fix.accuracyMeters.toDouble()+8)
    }
    return catalog.filter { it.entity.kind=="road" && it.entity.name.isNotBlank() && near(a,it) && near(b,it) }
      .map { it.entity.name }.distinct().singleOrNull()
  }
}

data class SmartPresence(val state: CurrentPlaceContext, val newlyConfirmed: Boolean = false,
  val confirmedExit: Boolean = false, val supportedSince: Long = 0, val ignored: Boolean = false)

/** Sticky identity, not sticky evidence: ambiguous fixes retain a label but never add time. */
class SmartPlaceTracker {
  private var lastAt=0L
  private var session: Long?=null
  private var candidate: ResolvedPlace?=null
  private var candidateAt=0L
  private var candidateCount=0
  private var exitAt=0L
  private var exitCount=0
  private var supportedSince=0L
  var state=CurrentPlaceContext(); private set
  fun reset() { lastAt=0; session=null; candidate=null; candidateCount=0; exitCount=0; supportedSince=0; state=CurrentPlaceContext() }
  fun accept(fix: LiveLocation, sessionStartedAt: Long?, resolver: PlaceResolver, saved: List<NamedPlaceEntity>): SmartPresence {
    if(fix.timestampMs<=lastAt || fix.timestampMs<=0 || !validCoordinates(fix.latitude,fix.longitude)) return SmartPresence(state,ignored=true)
    if(sessionStartedAt==null || sessionStartedAt<=0 || sessionStartedAt>fix.timestampMs) { reset(); lastAt=fix.timestampMs; return SmartPresence(state) }
    if(session!=sessionStartedAt || fix.timestampMs-lastAt>PLACE_FIX_GAP_MS) reset()
    session=sessionStartedAt; lastAt=fix.timestampMs
    val resolved=resolver.resolve(fix,saved)
    val current=state.place
    val updatedCurrent=current?.let { old -> resolver.candidates(saved).find { it.id==old.id } }
    // A deletion/geometry edit invalidates retention rather than sticking to an obsolete boundary.
    val compatible=current!=null && updatedCurrent?.boundary==current.boundary && updatedCurrent.name==current.name
    val same=compatible && resolved?.id==current?.id
    val outside=compatible && current!!.boundary.clearlyOutside(fix)
    if(outside) { if(exitCount++==0) exitAt=fix.timestampMs } else { exitCount=0; exitAt=0 }
    val exited=outside && exitCount>=3 && fix.timestampMs-exitAt>=PLACE_CONFIRM_MS
    if(resolved!=null && (!compatible || resolved.id!=current!!.id)) {
      if(candidate!=resolved) { candidate=resolved; candidateAt=fix.timestampMs; candidateCount=0 }
      candidateCount++
    } else { candidate=null; candidateCount=0 }
    val confirmed=candidate!=null && candidateCount>=3 && fix.timestampMs-candidateAt>=PLACE_CONFIRM_MS
    if(confirmed && (!compatible || exited || (resolved!!.boundary.area<current!!.boundary.area && current.boundary.encloses(resolved.boundary)))) {
      state=CurrentPlaceContext(candidate,true,false,fix.timestampMs,candidateAt,supportedAt=fix.timestampMs)
      supportedSince=candidateAt; exitCount=0
      return SmartPresence(state,true,exited,supportedSince)
    }
    if(same) {
      if(!state.supported) supportedSince=fix.timestampMs
      state=state.copy(place=resolved,supported=true,checkingBoundary=false,observedAt=fix.timestampMs,supportedAt=fix.timestampMs)
      return SmartPresence(state,supportedSince=supportedSince)
    }
    if(compatible && !exited) {
      state=state.copy(supported=false,checkingBoundary=true,observedAt=fix.timestampMs)
      return SmartPresence(state)
    }
    state=CurrentPlaceContext(nearbyName=resolver.nearby(fix),observedAt=fix.timestampMs)
    supportedSince=0
    return SmartPresence(state,confirmedExit=exited)
  }
}
