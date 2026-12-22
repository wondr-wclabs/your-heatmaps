package com.example.yourheatmaps.data.db

import androidx.room.*

@Entity(tableName = "sensor_sessions")
data class SensorSessionEntity(@PrimaryKey val id: String, val bootId: String,
  val startedAtMs: Long, val startElapsedNs: Long, val endedAtMs: Long? = null)

@Entity(tableName = "motion_summaries", foreignKeys = [ForeignKey(entity = SensorSessionEntity::class,
  parentColumns = ["id"], childColumns = ["sessionId"], onDelete = ForeignKey.CASCADE)],
  indices = [Index("sessionId"), Index("timestampMs")])
data class MotionSummaryEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0,
  val sessionId: String, val timestampMs: Long, val elapsedNs: Long, val motion: String,
  val sessionSteps: Long, val headingDegrees: Double?, val relativeHeightMeters: Double?)

@Entity(tableName = "position_estimates", foreignKeys = [ForeignKey(entity = SensorSessionEntity::class,
  parentColumns = ["id"], childColumns = ["sessionId"], onDelete = ForeignKey.CASCADE)],
  indices = [Index("sessionId"), Index("timestampMs")])
data class PositionEstimateEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0,
  val sessionId: String, val timestampMs: Long, val elapsedNs: Long,
  val eastMeters: Double, val northMeters: Double, val uncertaintyMeters: Double, val source: String)

@Entity(tableName = "sensor_calibrations")
data class SensorCalibrationEntity(@PrimaryKey val id: String = "walk", val strideMeters: Double,
  val headingOffsetDegrees: Double, val calibratedAtMs: Long)

@Dao
interface SensorDao {
  @Insert suspend fun start(session: SensorSessionEntity)
  @Query("UPDATE sensor_sessions SET endedAtMs = :end WHERE id = :session") suspend fun finish(session: String, end: Long)
  @Insert suspend fun summarize(summary: MotionSummaryEntity)
  @Insert suspend fun estimate(estimate: PositionEstimateEntity)
  @Upsert suspend fun calibrate(calibration: SensorCalibrationEntity)
  @Query("SELECT * FROM sensor_calibrations WHERE id = 'walk'") suspend fun calibration(): SensorCalibrationEntity?
  @Query("DELETE FROM motion_summaries WHERE timestampMs < :cutoff") suspend fun pruneSummaries(cutoff: Long)
  @Query("DELETE FROM position_estimates WHERE timestampMs < :cutoff") suspend fun pruneEstimates(cutoff: Long)
  @Query("DELETE FROM sensor_sessions WHERE endedAtMs IS NOT NULL AND endedAtMs < :cutoff") suspend fun pruneSessions(cutoff: Long)
  @Transaction suspend fun prune(cutoff: Long) { pruneSummaries(cutoff); pruneEstimates(cutoff); pruneSessions(cutoff) }
  @Query("DELETE FROM sensor_sessions") suspend fun clearSessions()
  @Query("DELETE FROM sensor_calibrations") suspend fun clearCalibrations()
  @Query("UPDATE sensor_sessions SET endedAtMs = startedAtMs WHERE endedAtMs IS NULL") suspend fun closeInterruptedSessions()
}
