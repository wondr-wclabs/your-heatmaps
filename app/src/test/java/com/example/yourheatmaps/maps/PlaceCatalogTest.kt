package com.example.yourheatmaps.maps

import com.example.yourheatmaps.data.*
import org.junit.Assert.*
import org.junit.Test

class PlaceCatalogTest {
  // Synthetic parser fixtures only; runtime downloads use real OSM responses.
  private val geometry="""[{"lat":6.499,"lon":3.399},{"lat":6.499,"lon":3.401},{"lat":6.501,"lon":3.401},{"lat":6.501,"lon":3.399},{"lat":6.499,"lon":3.399}]"""
  private fun way(tags: String="""{"building":"yes"}""",id: Int=1)= """{"type":"way","id":$id,"tags":$tags,"geometry":$geometry}"""
  private fun node(name: String="Mosque",id: Int=2)="""{"type":"node","id":$id,"lat":6.5,"lon":3.4,"tags":{"amenity":"place_of_worship","name":"$name"}}"""
  private fun parse(vararg features: String)=parsePlaceData("""{"elements":[${features.joinToString(",")}]}""",123)
  @Test fun uniqueNamedPointCanNameAnOtherwiseUnnamedMappedBuilding() {
    val rows=parse(way(),node())
    assertEquals("Mosque",rows.single { it.kind=="building" }.name)
    assertTrue(rows.all { it.id<0 && it.downloadedAt==123L })
  }
  @Test fun severalNamedPointsNeverGuessWhichBusinessOwnsBuilding() {
    assertEquals("",parse(way(),node(),node("Shop",3)).single { it.kind=="building" }.name)
  }
  @Test fun knownBuildingNameIsNeverReplacedWithNearbyBusiness() {
    assertEquals("Hall",parse(way("""{"building":"yes","name":"Hall"}"""),node()).single { it.kind=="building" }.name)
  }
  @Test fun roadsAreLinesAndSchoolCampusIsAnArea() {
    val rows=parse(way("""{"highway":"residential","name":"Road"}"""),way("""{"amenity":"university","name":"Campus"}""",2))
    assertEquals(1,rows.count { it.kind=="road" }); assertEquals(1,rows.count { it.kind=="area" })
    assertEquals("Road",PlaceResolver(rows.map(::decodeCatalogPlace)).roadAt(LiveLocation(6.499,3.3995,3f,100),LiveLocation(6.499,3.4005,3f,105)))
  }
  @Test fun overlappingRoadNamesRemainUnknown() {
    val rows=parse(way("""{"highway":"residential","name":"Road"}"""),way("""{"highway":"residential","name":"Other"}""",2))
    assertNull(PlaceResolver(rows.map(::decodeCatalogPlace)).roadAt(LiveLocation(6.499,3.3995,3f,100),LiveLocation(6.499,3.4005,3f,105)))
  }
  @Test(expected=IllegalStateException::class) fun timeoutPartialResultIsRejected() {
    parsePlaceData("""{"remark":"runtime error timeout","elements":[]}""",123)
  }
  @Test fun invalidOrUnclosedWayIsSkippedWithoutFabricatedPolygon() {
    assertTrue(parse("""{"type":"way","id":1,"tags":{"building":"yes"},"geometry":[{"lat":0,"lon":0},{"lat":0,"lon":1},{"lat":1,"lon":1},{"lat":1,"lon":0}]}""").isEmpty())
    assertTrue(parse("""{"type":"node","id":1,"lat":100,"lon":0,"tags":{"name":"Invalid"}}""").isEmpty())
  }
  @Test fun relationOnlyClosesWithRealMatchingEndpoints() {
    val a=GeoPoint(6.499,3.399); val b=GeoPoint(6.499,3.401); val c=GeoPoint(6.501,3.401); val d=GeoPoint(6.501,3.399)
    assertEquals(listOf(listOf(a,b,c,d,a)),stitchRings(listOf(listOf(a,b,c),listOf(a,d,c))))
    assertNull(stitchRings(listOf(listOf(a,b),listOf(c,d))))
  }
  @Test fun completeRelationGeometryIsParsedAndMissingMemberIsSkipped() {
    val relation="""{"type":"relation","id":1,"tags":{"type":"multipolygon","amenity":"university","name":"Campus"},"members":[{"type":"way","ref":2,"role":"outer","geometry":$geometry}]}"""
    assertEquals("MultiPolygon",com.google.gson.JsonParser.parseString(parse(relation).single().geometryJson).asJsonObject["type"].asString)
    assertTrue(parse(relation.replace("\"geometry\":$geometry","\"geometry\":[]")).isEmpty())
  }
  @Test fun queryIsBoundedAndIncludesWholeEnclosingEducationAreas() {
    val query=placeQuery(offlineBounds(6.5,3.4,1),6.5,3.4)
    assertTrue(query.contains("is_in(6.500000,3.400000)")); assertTrue(query.contains("pivot.containers"))
    assertTrue(query.contains("out geom 10001")); assertTrue(query.contains("timeout:25"))
  }
}
