package com.example.yourheatmaps.sensors

data class DiagnosticSample(val type: Int, val relativeNs: Long, val values: List<Float>, val accuracy: Int)

/** Explicit, bounded memory-only diagnostic clip; no coordinates, radio IDs or automatic export. */
class DiagnosticCapture(private val maxDurationNs: Long = 600_000_000_000L,
  private val maxBytes: Long = 50L*1024*1024, private val expiresNs: Long = 86_400_000_000_000L) {
  private val samples = ArrayList<DiagnosticSample>()
  private var bytes = 0L
  private var startNs: Long? = null
  private var recording = false
  @Synchronized fun start(nowNs: Long) {
    samples.clear(); bytes = 0; startNs = nowNs; recording = true
  }
  @Synchronized fun record(event: SensorObservation) {
    val start = startNs ?: return
    if (!recording || event.elapsedNs < start) return
    val size = 256L + event.values.size*32L // conservative memory/JSON allowance per record
    if (event.elapsedNs-start > maxDurationNs || bytes+size > maxBytes) { recording = false; return }
    samples.add(DiagnosticSample(event.type, event.elapsedNs-start, event.values.toList(), event.accuracy)); bytes += size
  }
  @Synchronized fun stop() { recording = false }
  @Synchronized fun clear() { samples.clear(); bytes = 0; startNs = null; recording = false }
  @Synchronized fun snapshot(nowNs: Long): List<DiagnosticSample> {
    expire(nowNs)
    return samples.toList()
  }
  @Synchronized fun count(nowNs: Long): Int { expire(nowNs); return samples.size }
  @Synchronized fun active(nowNs: Long): Boolean {
    expire(nowNs)
    if (nowNs-(startNs ?: nowNs) > maxDurationNs) recording = false
    return recording
  }
  private fun expire(nowNs: Long) {
    if (startNs?.let { nowNs-it !in 0..expiresNs } == true) clear()
  }
}
