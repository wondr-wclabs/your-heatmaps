package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.NamedPlaceDao
import com.example.yourheatmaps.data.db.NamedPlaceEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.*
import org.junit.Test

class NamedPlacesTest {
  private val home = NamedPlaceEntity(1, "House", 6.5, 3.4, 50.0)
  private val fix = LiveLocation(6.5, 3.4, 5f, 1_700_000_000_000L)

  @Test fun accurateFixInsideOnlyPlaceMatches() {
    assertEquals(home, matchNamedPlace(fix, listOf(home)))
  }
  @Test fun uncertaintyLargerThanBoundaryDoesNotMatch() {
    assertNull(matchNamedPlace(fix.copy(accuracyMeters = 70f), listOf(home)))
  }
  @Test fun unknownAccuracyCannotSelectAPlace() {
    assertNull(matchNamedPlace(fix.copy(accuracyMeters = Float.NaN), listOf(home)))
    assertNull(matchNamedPlace(fix.copy(accuracyMeters = -1f), listOf(home)))
    assertNull(matchNamedPlace(null, listOf(home)))
  }
  @Test fun overlappingPlacesAreAmbiguousRatherThanInventingRoomDetection() {
    val workroom = home.copy(id = 2, name = "Workroom", radiusMeters = 25.0)
    assertNull(matchNamedPlace(fix, listOf(home, workroom)))
  }
  @Test fun anotherBoundaryIntersectingAccuracyDiskIsAmbiguous() {
    val adjacent = home.copy(id = 2, name = "Gym", latitude = 6.50054, radiusMeters = 50.0)
    assertNull(matchNamedPlace(fix.copy(accuracyMeters = 20f), listOf(home, adjacent)))
  }
  @Test fun outsidePlaceDoesNotMatch() {
    assertNull(matchNamedPlace(fix.copy(latitude = 7.0), listOf(home)))
  }
  @Test fun distanceIsMeasuredInMetersAndHandlesDateline() {
    assertEquals(0.0, distanceMeters(6.5, 3.4, 6.5, 3.4), 0.001)
    assertEquals(111.195, distanceMeters(0.0, 0.0, 0.001, 0.0), 0.1)
    assertTrue(distanceMeters(0.0, 179.999, 0.0, -179.999) < 223)
  }
  @Test fun savedNameIsTrimmedAndBoundaryValidated() = runTest {
    val dao = TestPlacesDao()
    val repository = NamedPlaceRepository(dao)
    repository.save(home.copy(name = "  House  "))
    assertEquals("House", dao.places.value.single().name)
    for (invalid in listOf(home.copy(name = " "), home.copy(radiusMeters = 1.0),
      home.copy(radiusMeters = Double.NaN), home.copy(latitude = 91.0), home.copy(name = "x".repeat(61)))) {
      assertTrue(runCatching { repository.save(invalid) }.exceptionOrNull() is IllegalArgumentException)
    }
  }
  @Test fun renameUpdatesSamePlaceAndDeleteRemovesOnlyName() = runTest {
    val dao = TestPlacesDao()
    val repository = NamedPlaceRepository(dao)
    repository.save(home)
    repository.save(home.copy(name = "Home"))
    assertEquals(1, dao.places.value.size)
    assertEquals("Home", dao.places.value.single().name)
    repository.delete(home.id)
    assertTrue(dao.places.value.isEmpty())
  }
  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  @Test fun queuedPreDeletePlaceSaveCannotRepopulateHistory() = runTest {
    val dao = TestPlacesDao(); val mutex = Mutex(locked = true)
    var generation = 0L
    val repository = NamedPlaceRepository(dao, mutex, writeGeneration = { generation })
    var rejected = false
    val pending = launch {
      rejected = runCatching { repository.save(home) }.exceptionOrNull() is IllegalStateException
    }
    runCurrent(); generation++ // deletion invalidates writes queued under the previous generation
    mutex.unlock(); pending.join()
    assertTrue(rejected); assertTrue(dao.places.value.isEmpty())
  }
  @Test fun placeSavesAreRejectedDuringDeletion() = runTest {
    val dao = TestPlacesDao(); val repository = NamedPlaceRepository(dao, canWrite = { false })
    assertTrue(runCatching { repository.save(home) }.exceptionOrNull() is IllegalStateException)
    assertTrue(dao.places.value.isEmpty())
  }
}

private class TestPlacesDao : NamedPlaceDao {
  val places = MutableStateFlow<List<NamedPlaceEntity>>(emptyList())
  override fun observePlaces() = places
  override suspend fun readPlaces() = places.value
  override suspend fun save(place: NamedPlaceEntity) {
    places.value = places.value.filterNot { it.id == place.id } + place
  }
  override suspend fun delete(id: Long) { places.value = places.value.filterNot { it.id == id } }
  override suspend fun clearAll() { places.value = emptyList() }
}
