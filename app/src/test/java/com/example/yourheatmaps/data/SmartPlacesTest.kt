package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.*
import org.junit.Assert.*
import org.junit.Test

class SmartPlacesTest {
  private val t=1_700_000_000_000L
  private val gym=NamedPlaceEntity(id=1,name="Gym",latitude=6.5,longitude=3.4,radiusMeters=50.0)
  private val campus=NamedPlaceEntity(id=2,name="Campus",latitude=6.5,longitude=3.4,radiusMeters=300.0,placeType="area")
  private fun fix(offset: Long, lat: Double=6.5, lng: Double=3.4, accuracy: Float=3f)=LiveLocation(lat,lng,accuracy,t+offset)
  private fun square(half: Double)="""{"type":"Polygon","coordinates":[[[${3.4-half},${6.5-half}],[${3.4+half},${6.5-half}],[${3.4+half},${6.5+half}],[${3.4-half},${6.5+half}],[${3.4-half},${6.5-half}]]]}"""
  private fun mapped(id: Long=-10,name: String="Library",kind: String="building",geometry: String=square(.0003))=
    decodeCatalogPlace(MapPlaceEntity(id,name,kind,geometry,t))
  private fun confirm(tracker: SmartPlaceTracker, resolver: PlaceResolver, places: List<NamedPlaceEntity>)=
    listOf(0L,5_000,10_000).map { tracker.accept(fix(it),t,resolver,places) }.last()

  @Test fun nestedPlaceNamesShowLeafAndCampus() {
    val result=confirm(SmartPlaceTracker(),PlaceResolver(emptyList()),listOf(campus,gym))
    assertEquals("Gym",result.state.place!!.name); assertEquals("Campus",result.state.place!!.contextPath)
    assertEquals("At Gym · Campus",result.state.label(t+10_000,true))
  }
  @Test fun boundaryNoiseRetainsIdentityButPausesEvidence() {
    val tracker=SmartPlaceTracker(); val resolver=PlaceResolver(emptyList())
    confirm(tracker,resolver,listOf(gym))
    val uncertain=tracker.accept(fix(15_000,lng=3.40045,accuracy=10f),t,resolver,listOf(gym))
    assertEquals("Gym",uncertain.state.place!!.name); assertFalse(uncertain.state.supported)
    assertTrue(uncertain.state.checkingBoundary); assertEquals("At Gym",uncertain.state.label(t+15_000,true))
    assertEquals("Last at Gym",uncertain.state.label(t+50_000,true))
    val recovered=tracker.accept(fix(20_000),t,resolver,listOf(gym))
    assertEquals(t+20_000,recovered.supportedSince)
  }
  @Test fun clearBuildingExitFallsBackToEnclosingCampus() {
    val tracker=SmartPlaceTracker(); val resolver=PlaceResolver(emptyList()); val places=listOf(campus,gym)
    confirm(tracker,resolver,places)
    val result=listOf(15_000L,20_000,25_000).map { tracker.accept(fix(it,lng=3.401),t,resolver,places) }.last()
    assertTrue(result.confirmedExit); assertEquals("Campus",result.state.place!!.name)
    val outside=listOf(30_000L,35_000,40_000).map { tracker.accept(fix(it,lng=3.405),t,resolver,places) }.last()
    assertTrue(outside.confirmedExit); assertNull(outside.state.place)
  }
  @Test fun campusCanRefineToInnerBuildingWithoutLeavingCampus() {
    val tracker=SmartPlaceTracker(); val resolver=PlaceResolver(emptyList()); val places=listOf(campus,gym)
    listOf(0L,5_000,10_000).forEach { tracker.accept(fix(it,lng=3.401),t,resolver,places) }
    assertEquals("Campus",tracker.state.place!!.name)
    listOf(15_000L,20_000,25_000).forEach { tracker.accept(fix(it),t,resolver,places) }
    assertEquals("Gym",tracker.state.place!!.name); assertEquals("Campus",tracker.state.place!!.contextPath)
  }
  @Test fun unrelatedOverlappingPlacesDoNotInventNestedContext() {
    val a=gym.copy(radiusMeters=100.0); val b=gym.copy(id=3,name="Shop",longitude=3.4003,radiusMeters=100.0)
    assertNull(PlaceResolver(emptyList()).resolve(fix(0),listOf(a,b)))
  }
  @Test fun downloadedBuildingOverridesSavedRadiusAndUserNameOverridesMapAlias() {
    val resolver=PlaceResolver(listOf(mapped(),mapped(-20,"University","area",square(.003))))
    val candidate=resolver.resolve(fix(0),listOf(gym))!!
    assertEquals("Gym",candidate.name); assertEquals("saved_mapped_building",candidate.source)
    assertNotNull(candidate.boundaryJson); assertEquals("University",candidate.contextPath)
    // This fix is within the 50m saved radius, but clearly outside the 33m mapped building.
    assertNull(resolver.resolve(fix(0,lng=3.4004),listOf(gym.copy(useMappedBuilding=true)))?.takeIf { it.id==gym.id })
    assertEquals(gym.id,resolver.resolve(fix(0,lng=3.4004),listOf(gym.copy(useMappedBuilding=false)))!!.id)
  }
  @Test fun mappedVenueWorksWithoutPersonalName() {
    val result=confirm(SmartPlaceTracker(),PlaceResolver(listOf(mapped())),emptyList())
    assertEquals("Library",result.state.place!!.name); assertEquals("osm",result.state.place!!.source)
  }
  @Test fun loneMapPointOnlySupportsNearNotVenueTime() {
    val point=mapped(geometry="""{"type":"Point","coordinates":[3.4,6.5]}""")
    val result=confirm(SmartPlaceTracker(),PlaceResolver(listOf(point)),emptyList())
    assertNull(result.state.place); assertEquals("Near Library",result.state.label(t+10_000,true))
    assertEquals("Place not identified",result.state.label(t+50_000,true))
  }
  @Test fun gapsSessionsAndEditsRequireFreshConfirmation() {
    val tracker=SmartPlaceTracker(); val resolver=PlaceResolver(emptyList())
    confirm(tracker,resolver,listOf(gym))
    assertNull(tracker.accept(fix(50_000),t,resolver,listOf(gym)).state.place)
    assertNull(tracker.accept(fix(55_000),t+55_000,resolver,listOf(gym)).state.place)
    listOf(60_000L,65_000).forEach { tracker.accept(fix(it),t+55_000,resolver,listOf(gym)) }
    assertNotNull(tracker.state.place)
    assertNull(tracker.accept(fix(70_000),t+55_000,resolver,listOf(gym.copy(name="Renamed"))).state.place)
  }
  @Test fun duplicateOutOfOrderInvalidAndCoarseFixesDoNotConfirm() {
    val tracker=SmartPlaceTracker(); val resolver=PlaceResolver(emptyList())
    tracker.accept(fix(0),t,resolver,listOf(gym))
    assertTrue(tracker.accept(fix(0),t,resolver,listOf(gym)).ignored)
    assertTrue(tracker.accept(fix(5_000,lat=Double.NaN),t,resolver,listOf(gym)).ignored)
    listOf(5_000L,10_000,15_000).forEach { tracker.accept(fix(it,accuracy=100f),t,resolver,listOf(gym)) }
    assertNull(tracker.state.place)
  }
  @Test fun holesAndIncompletePolygonsAreNotInside() {
    val polygon=decodeBoundary("""{"type":"Polygon","coordinates":[[[3.399,6.499],[3.401,6.499],[3.401,6.501],[3.399,6.501],[3.399,6.499]],[[3.3998,6.4998],[3.4002,6.4998],[3.4002,6.5002],[3.3998,6.5002],[3.3998,6.4998]]]}""")!!
    assertFalse(polygon.contains(GeoPoint(6.5,3.4)))
    assertFalse(polygon.encloses(PlaceBoundary.Circle(GeoPoint(6.5,3.4),50.0)))
    assertNull(decodeBoundary("""{"type":"Polygon","coordinates":[[[0,0],[1,0],[1,1],[0,1]]]}"""))
    assertNull(decodeBoundary("""{"type":"Polygon","coordinates":[[[0,0],[0,0],[0,0],[0,0]]]}"""))
  }
  @Test fun circleContainmentIncludesFullChildRadius() {
    val parent=PlaceBoundary.Circle(GeoPoint(6.5,3.4),50.0)
    assertTrue(parent.encloses(PlaceBoundary.Circle(GeoPoint(6.5,3.4),40.0)))
    assertFalse(parent.encloses(PlaceBoundary.Circle(GeoPoint(6.5,3.4002),40.0)))
  }
  @Test fun historicalMapMatchingIsExplicitlyReconstructedAndNeverRewritesSnapshot() {
    val samples=listOf(0L,5_000,10_000,15_000).map { LocationSampleEntity(id=it+1,visitId=1,
      latitude=6.5,longitude=3.4,accuracyMeters=3f,timestampMs=t+it,sessionStartedAtMs=t) }
    val result=buildPlaceHistory(emptyList(),emptyList(),samples,emptyList(),t,t+20_000,catalog=listOf(mapped()))
    assertEquals(15_000L,result.namedMs); assertTrue(result.entries.single().reconstructed)
    assertEquals("Library",result.places.single().name)
    val snapshot=PlaceStayEntity(placeId=1,placeName="Original",latitude=6.5,longitude=3.4,radiusMeters=50.0,
      startedAt=t,endedAt=t+15_000,sessionStartedAtMs=t,isOpen=false)
    val preserved=buildPlaceHistory(listOf(snapshot),emptyList(),samples,emptyList(),t,t+20_000,catalog=listOf(mapped()))
    assertEquals("Original",preserved.places.single().name); assertFalse(preserved.reconstructed)
  }
}
