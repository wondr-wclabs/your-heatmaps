package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.LocationVisitDao
import com.example.yourheatmaps.data.db.LocationVisitEntity
import com.example.yourheatmaps.data.db.LocationSampleEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultLocationRepositoryTest {

  private val dao = FakeLocationVisitDao()
  private val repository = DefaultLocationRepository(dao, maxGapMs = MAX_GAP_MS)

  @Test
  fun firstSample_createsZeroDurationVisit() = runTest {
    repository.recordLocation(latitude = 51.5001, longitude = -0.1001, timestampMs = T0)

    val visit = dao.visits.single()
    assertEquals(GridCell.from(51.5001, -0.1001), GridCell(visit.cellLat, visit.cellLng))
    assertEquals(T0, visit.startedAt)
    assertEquals(T0, visit.endedAt)
  }

  @Test
  fun consecutiveSamples_sameCellWithinGap_extendVisit() = runTest {
    repository.recordLocation(latitude = 51.5001, longitude = -0.1001, timestampMs = T0)
    repository.recordLocation(latitude = 51.5002, longitude = -0.1002, timestampMs = T0 + 60_000)

    val visit = dao.visits.single()
    assertEquals(T0, visit.startedAt)
    assertEquals(T0 + 60_000, visit.endedAt)
  }

  @Test
  fun movement_closesPreviousCellAndCreatesNonOverlappingVisit() = runTest {
    repository.recordLocation(latitude = 51.5001, longitude = -0.1001, timestampMs = T0)
    repository.recordLocation(latitude = 51.5101, longitude = -0.1101, timestampMs = T0 + 60_000)

    assertEquals(2, dao.visits.size)
    assertEquals(T0 + 60_000, dao.visits[0].endedAt)
    assertEquals(T0 + 60_000, dao.visits[1].startedAt)
  }

  @Test
  fun sameCell_afterLongGap_startsNewVisit() = runTest {
    repository.recordLocation(latitude = 51.5001, longitude = -0.1001, timestampMs = T0)
    repository.recordLocation(latitude = 51.5001, longitude = -0.1001, timestampMs = T0 + MAX_GAP_MS + 1)

    assertEquals(2, dao.visits.size)
  }

  @Test
  fun outOfOrderSample_isIgnored() = runTest {
    repository.recordLocation(latitude = 51.5001, longitude = -0.1001, timestampMs = T0)
    repository.recordLocation(latitude = 51.5001, longitude = -0.1001, timestampMs = T0 - 1)

    assertEquals(1, dao.visits.size)
    assertEquals(T0, dao.visits.single().endedAt)
  }

  @Test
  fun clearHistory_removesEveryVisit() = runTest {
    repository.recordLocation(latitude = 51.5001, longitude = -0.1001, timestampMs = T0)
    repository.clearHistory()

    assertEquals(emptyList<LocationVisitEntity>(), dao.visits)
  }

  @Test
  fun resumingTracking_doesNotCountPausedTime() = runTest {
    repository.recordLocation(51.5001, -0.1001, T0)
    repository.recordLocation(51.5001, -0.1001, T0 + 30_000)
    repository.recordLocation(51.5001, -0.1001, T0 + 90_000, sessionStartedAtMs = T0 + 80_000)
    assertEquals(2, dao.visits.size)
    assertEquals(T0 + 30_000, dao.visits.first().endedAt)
    assertEquals(T0 + 90_000, dao.visits.last().startedAt)
  }

  @Test fun rawFixKeepsUnroundedCoordinatesAndAccuracy() = runTest {
    repository.recordLocation(6.500123456, 3.400987654, T0, accuracyMeters = 4.5f)
    val sample = dao.samples.single()
    assertEquals(6.500123456, sample.latitude, 0.0)
    assertEquals(3.400987654, sample.longitude, 0.0)
    assertEquals(4.5f, sample.accuracyMeters)
    assertEquals(dao.visits.single().id, sample.visitId)
    assertEquals(T0, dao.visits.single().lastFixAt)
  }

  @Test fun pauseEndpointDoesNotInventAnotherGpsMeasurement() = runTest {
    repository.recordLocation(6.500123456, 3.400987654, T0, accuracyMeters = 4.5f)
    repository.finishVisit(T0 + 30_000)
    assertEquals(1, dao.samples.size)
    assertEquals(T0, dao.visits.single().lastFixAt)
    assertEquals(T0 + 30_000, dao.visits.single().endedAt)
  }

  @Test fun invalidCoordinatesCannotCreateHistory() = runTest {
    val error = runCatching { repository.recordLocation(Double.NaN, 3.4, T0) }.exceptionOrNull()
    org.junit.Assert.assertTrue(error is IllegalArgumentException)
    assertEquals(0, dao.visits.size)
  }

  @Test fun oldRawFixesArePrunedButDwellVisitsRemain() = runTest {
    repository.recordLocation(6.5, 3.4, T0)
    repository.recordLocation(6.5, 3.4, T0 + DefaultLocationRepository.RAW_SAMPLE_RETENTION_MS + 1)
    assertEquals(2, dao.visits.size)
    assertEquals(1, dao.samples.size)
  }

  companion object {
    private const val T0 = 1_700_000_000_000L
    private const val MAX_GAP_MS = 5 * 60 * 1000L
  }
}

private class FakeLocationVisitDao : LocationVisitDao {
  val visits = mutableListOf<LocationVisitEntity>()
  val samples = mutableListOf<LocationSampleEntity>()
  private val revisions = MutableStateFlow(0)
  private var nextId = 1L

  private fun revise() {
    revisions.value++
  }

  override suspend fun insert(visit: LocationVisitEntity): Long {
    visits += visit.copy(id = nextId)
    revise()
    return nextId++
  }

  override suspend fun extend(id: Long, timestampMs: Long) {
    visits.indices.forEach { index ->
      if (visits[index].id == id) visits[index] = visits[index].copy(endedAt = timestampMs)
    }
    revise()
  }

  override suspend fun update(visit: LocationVisitEntity) {
    visits[visits.indexOfFirst { it.id == visit.id }] = visit
    revise()
  }
  override suspend fun insertSample(sample: LocationSampleEntity) { samples += sample }
  override suspend fun pruneSamples(beforeMs: Long) { samples.removeAll { it.timestampMs < beforeMs } }

  override suspend fun latestVisit(): LocationVisitEntity? =
    visits.maxWithOrNull(compareBy<LocationVisitEntity> { it.endedAt }.thenBy { it.id })

  override fun observeAllVisits(): Flow<List<LocationVisitEntity>> =
    revisions.map { visits.toList() }

  override fun observeRecentSamples(sinceMs: Long, limit: Int): Flow<List<LocationSampleEntity>> =
    revisions.map { samples.filter { it.timestampMs >= sinceMs }.sortedByDescending { it.timestampMs }.take(limit) }

  override fun observeHistorySamples(start: Long, end: Long, limit: Int) =
    revisions.map { samples.filter { it.timestampMs >= start && it.timestampMs < end }.sortedByDescending { it.timestampMs }.take(limit) }
  override suspend fun historySamples(start: Long, end: Long, limit: Int) =
    samples.filter { it.timestampMs >= start && it.timestampMs < end }.sortedByDescending { it.timestampMs }.take(limit)
  override suspend fun historyVisits(start: Long, end: Long) =
    visits.filter { it.endedAt >= start && it.startedAt < end }

  override suspend fun clearAll() {
    visits.clear()
    samples.clear()
    revise()
  }
}
