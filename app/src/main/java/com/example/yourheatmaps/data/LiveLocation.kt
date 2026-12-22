package com.example.yourheatmaps.data

data class LiveLocation(
  val latitude: Double,
  val longitude: Double,
  val accuracyMeters: Float,
  val timestampMs: Long,
)

fun com.example.yourheatmaps.data.db.LocationVisitEntity.lastMeasurement(): LiveLocation? {
  val latitude = lastLatitude ?: return null
  val longitude = lastLongitude ?: return null
  val fixAt = lastFixAt ?: return null
  return LiveLocation(latitude, longitude, lastAccuracyMeters ?: Float.NaN, fixAt)
}

fun formatLocationAccuracy(location: LiveLocation?): String =
  if (location == null || !location.accuracyMeters.isFinite() || location.accuracyMeters < 0) {
    "Accuracy unavailable · not room-level positioning"
  } else {
    java.lang.String.format(java.util.Locale.US, "Accuracy radius ~%.1f m (%.1f ft) · estimate",
      location.accuracyMeters, location.accuracyMeters * 3.28084)
  }
